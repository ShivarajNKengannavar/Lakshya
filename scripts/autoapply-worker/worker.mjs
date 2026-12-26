// Lakshya auto-apply worker. Two ways to run it:
//   npm start         one batch, then exit: what .github/workflows/autoapply.yml runs every 2 hours
//   npm run watch     stays running and applies within seconds of each approval (on your computer or any always-on
//                     machine). It waits on Lakshya's long poll, so it costs no database work while nothing happens. It does what the browser extension does (extension/background.js), with
// the same filler (extension/autofill.js) and the same safety rules:
//   - only jobs you approved, only on company application systems listed in extension/sites.js (Greenhouse, Lever,
//     Ashby, Workable, SmartRecruiters, Recruitee): public forms that need no login. Never job boards such as
//     LinkedIn or Naukri, which forbid automation;
//   - Practice mode never submits; Auto-submit submits only when every required question has a known answer;
//   - CAPTCHAs and bot checks are never solved or bypassed: that job becomes "Needs you";
//   - once Submit has been pressed it never retries, so you never apply twice.
// Logs show counts only (the repository's logs are public): no names, emails, answers, job links or keys.
//
// Settings (environment variables):
//   LAKSHYA_BACKEND_URL   your Lakshya address, e.g. https://lakshya-xxxx.onrender.com
//   LAKSHYA_WORKER_KEY    a device key (Lakshya Settings, Connected devices, type "Browser extension")
//   LAKSHYA_MAX_JOBS      applications per run in batch mode (default 5)
//   LAKSHYA_WORKER_WATCH  1 to stay running (same as: npm run watch / node worker.mjs --watch)
//   LAKSHYA_WORKER_NAME   optional name shown on Lakshya's queue dashboard (default: this computer's name)
//   CHROME_PATH           optional: use an installed Chrome instead of Playwright's Chromium
//   LAKSHYA_WORKER_TEST_PAGE  tests only: a page on 127.0.0.1/localhost opened instead of the real application page
import { chromium } from 'playwright-core'
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { dirname, join } from 'node:path'
import vm from 'node:vm'
import { hostname } from 'node:os'

const here = dirname(fileURLToPath(import.meta.url))
const FILLER = readFileSync(join(here, '..', '..', 'extension', 'autofill.js'), 'utf8')
// The same list of supported sites and form addresses as the extension (one file, so they cannot drift apart).
vm.runInThisContext(readFileSync(join(here, '..', '..', 'extension', 'sites.js'), 'utf8'))
const { supportedHost, applicationUrl, allowedLanding } = globalThis.__lakshyaSites
const BASE = (process.env.LAKSHYA_BACKEND_URL || '').trim().replace(/\/+$/, '')
const KEY = (process.env.LAKSHYA_WORKER_KEY || '').trim()
const MAX_JOBS = Math.max(1, Math.min(20, parseInt(process.env.LAKSHYA_MAX_JOBS || '5', 10) || 5))
const TEST_PAGE = (process.env.LAKSHYA_WORKER_TEST_PAGE || '').trim()
const sleep = ms => new Promise(r => setTimeout(r, ms))
const counts = { submitted: 0, practice: 0, needsYou: 0, failed: 0, errors: 0 }

function say(text) { console.log(text) } // never pass personal data here

// The queue records which worker holds each job (shown on Lakshya's queue dashboard).
const WORKER = (process.env.LAKSHYA_WORKER_NAME || (process.env.GITHUB_RUN_ID ? 'github-actions-' + process.env.GITHUB_RUN_ID : 'worker-' + hostname()))
  .replace(/[^A-Za-z0-9 ._:-]/g, '').slice(0, 80) || 'worker'
const HEARTBEAT_MS = 60000

class StopRun extends Error {}          // stop: e.g. the key was refused
class Unreachable extends Error {}      // try again later: network down or Lakshya restarting
const WATCH = process.argv.includes('--watch') || process.env.LAKSHYA_WORKER_WATCH === '1'
const LONG_POLL_SECONDS = 50

async function api(path, options = {}) {
  let res
  try {
    res = await fetch(BASE + '/api' + path, { ...options, cache: 'no-store', signal: AbortSignal.timeout(90000),
      headers: { Authorization: 'Bearer ' + KEY, 'X-Lakshya-Worker': WORKER, ...(options.body ? { 'Content-Type': 'application/json' } : {}) } })
  } catch { throw new Unreachable('Lakshya could not be reached.') }
  if (res.status === 502 || res.status === 503 || res.status === 504) throw new Unreachable('Lakshya is restarting.')
  if (res.status === 401 || res.status === 403) throw new StopRun('The worker key was refused. Create a new "Browser extension" key in Lakshya and update the LAKSHYA_WORKER_KEY secret.')
  return res
}
async function report(id, body) {
  const res = await api('/autoapply/' + id + '/report', { method: 'POST', body: JSON.stringify(body) })
  if (!res.ok) counts.errors++
}

async function wakeUp() {
  // Render's free plan sleeps after 15 minutes without visits; the first request wakes it (about a minute).
  for (let waited = 0; waited <= 180000; waited += 10000) {
    try {
      const r = await fetch(BASE + '/actuator/health', { cache: 'no-store' })
      if (r.ok) return true
    } catch { /* still starting */ }
    await sleep(10000)
  }
  return false
}

async function inject(page) { await page.evaluate(FILLER) } // evaluate is not blocked by the page's script policy
async function fill(page, task, resume) {
  await inject(page)
  return page.evaluate(([t, r]) => globalThis.__lakshya.fill(t, r), [{ fill: task.fill, answers: task.answers }, resume])
}

async function applyOne(browser, task) {
  let url
  try { url = new URL(task.url) } catch { await report(task.applicationId, { outcome: 'FAILED', message: 'The job link is not valid.' }); counts.failed++; return }
  if (url.protocol !== 'https:' || !supportedHost(url.hostname)) {
    await report(task.applicationId, { outcome: 'FAILED', message: 'Unsupported application site.' }); counts.failed++; return
  }
  const startHost = url.hostname
  url = applicationUrl(url.href) // straight to the form, e.g. Ashby /application, Workable /apply/, Recruitee /c/new
  const target = TEST_PAGE || url.href

  let resume = null
  if (task.resumeAvailable) {
    const r = await api('/autoapply/resume?applicationId=' + encodeURIComponent(task.applicationId))
    if (r.ok) resume = { filename: task.resumeFilename || 'resume.pdf', base64: Buffer.from(await r.arrayBuffer()).toString('base64') }
  }

  const context = await browser.newContext({ locale: 'en-US' }) // fresh session for every application
  const page = await context.newPage()
  try {
    try { await page.goto(target, { waitUntil: 'load', timeout: 45000 }) }
    catch { await report(task.applicationId, { outcome: 'FAILED', message: 'The application page did not load.' }); counts.failed++; return }
    await sleep(3000) // let the application form render
    // A closed job can redirect anywhere; fill only the application form we expected (Recruitee may use the company's domain).
    if (!TEST_PAGE && !allowedLanding(startHost, page.url())) {
      await report(task.applicationId, { outcome: 'FAILED', message: 'The job link led to a different website; the job may be closed.' }); counts.failed++; return
    }
    await inject(page)
    await page.evaluate(() => globalThis.__lakshya.dismissCookies()).catch(() => null) // fresh browser: close the cookie banner (prefers "reject")
    await sleep(500)

    const result = await fill(page, task, resume)
    if (result && result.fieldsSeen === 0 && result.captcha) {
      // Some sites (e.g. SmartRecruiters) show a bot check instead of the form to automated browsers. Never bypassed.
      await report(task.applicationId, { outcome: 'NEEDS_YOU', message: 'This site shows a bot check (CAPTCHA) to automated browsers. Open the job and apply yourself.', unanswered: ['CAPTCHA check'] })
      counts.needsYou++; return
    }
    if (!result || result.fieldsSeen === 0) {
      await report(task.applicationId, { outcome: 'FAILED', message: 'Could not find the application form on the page.' }); counts.failed++; return
    }
    const summary = `Filled ${result.filled.length} field${result.filled.length === 1 ? '' : 's'}` +
      (result.resumeAttached ? ' and attached your résumé' + (task.resumeLabel ? ' "' + task.resumeLabel + '"' : '') : '') +
      (result.unanswered.length ? `. Still needs you: ${result.unanswered.join('; ')}` : '.')

    if (task.mode !== 'AUTO_SUBMIT') {
      await report(task.applicationId, { outcome: 'REVIEW',
        message: summary + ' Practice run by the auto-apply worker: nothing was submitted. Open the job to apply yourself, or switch to Auto-submit.' })
      counts.practice++; return
    }
    if (result.captcha) {
      await report(task.applicationId, { outcome: 'NEEDS_YOU', message: 'The site shows a CAPTCHA. Open the job and apply yourself.', unanswered: ['CAPTCHA check'] })
      counts.needsYou++; return
    }
    if (result.unanswered.length) {
      await report(task.applicationId, { outcome: 'NEEDS_YOU', message: summary, unanswered: result.unanswered }); counts.needsYou++; return
    }
    if (!result.canSubmit) {
      await report(task.applicationId, { outcome: 'FAILED', message: 'Filled the form but could not find its Submit button.' }); counts.failed++; return
    }
    // Forms disable Submit while the résumé uploads (Workable): wait until it can be pressed. Nothing has been sent yet,
    // so if it never becomes ready a later retry is safe.
    let ready = false
    for (let waited = 0; waited <= 20000 && !ready; waited += 1000) {
      try { await inject(page); ready = await page.evaluate(() => globalThis.__lakshya.submitReady()) } catch { /* re-rendering */ }
      if (!ready) await sleep(1000)
    }
    if (!ready) {
      await report(task.applicationId, { outcome: 'FAILED', message: 'The Submit button stayed disabled (the résumé may not have finished uploading).' }); counts.failed++; return
    }

    // Point of no return: from here on, never report FAILED (that would allow a retry and a duplicate application).
    try {
      await page.evaluate(() => globalThis.__lakshya.submit())
      for (let waited = 0; waited < 30000; waited += 2500) {
        await sleep(2500)
        let st = null
        try { await inject(page); st = await page.evaluate(() => globalThis.__lakshya.status()) } catch { continue } // page navigating
        if (st && st.confirmation) {
          await report(task.applicationId, { outcome: 'SUBMITTED', message: summary, confirmation: st.confirmation }); counts.submitted++; return
        }
        if (st && (st.captcha || st.errors.length)) {
          await report(task.applicationId, { outcome: 'NEEDS_YOU', message: 'The form was not accepted. Open the job and check it.',
            unanswered: st.captcha ? ['CAPTCHA check'] : st.errors }); counts.needsYou++; return
        }
      }
      await report(task.applicationId, { outcome: 'NEEDS_YOU',
        message: 'Submit was pressed but no confirmation appeared. Check your email or the job page before trying again, so you do not apply twice.' })
      counts.needsYou++
    } catch (e) {
      if (e instanceof StopRun) throw e
      await report(task.applicationId, { outcome: 'NEEDS_YOU',
        message: 'Something went wrong after Submit was pressed. Check your email or the job page before trying again, so you do not apply twice.' })
      counts.needsYou++
    }
  } finally {
    await context.close().catch(() => {})
  }
}

/** One job: keep the lease with a heartbeat while filling, and report a failure if something unexpected happens. */
async function handle(browser, task) {
  const heartbeat = setInterval(() => { api('/autoapply/' + task.applicationId + '/heartbeat', { method: 'POST' }).catch(() => {}) }, HEARTBEAT_MS)
  try { await applyOne(browser, task) }
  catch (e) {
    if (e instanceof StopRun || e instanceof Unreachable) throw e
    counts.errors++
    // Before Submit: safe to let Lakshya retry later (the queue retries with backoff, 3 attempts in all).
    await report(task.applicationId, { outcome: 'FAILED', message: 'The worker hit an unexpected problem.' }).catch(() => {})
  } finally { clearInterval(heartbeat) }
}

function checkSettings() {
  if (!BASE || !KEY) { say('Auto-apply worker is not set up (LAKSHYA_BACKEND_URL or LAKSHYA_WORKER_KEY missing). Nothing to do.'); return false }
  if (TEST_PAGE) {
    const t = new URL(TEST_PAGE)
    if (!['127.0.0.1', 'localhost'].includes(t.hostname)) { say('LAKSHYA_WORKER_TEST_PAGE must be on 127.0.0.1 or localhost.'); return false }
    say('Test mode: application pages are replaced by a local test page.')
  }
  return true
}
const launch = () => chromium.launch({ headless: true, ...(process.env.CHROME_PATH ? { executablePath: process.env.CHROME_PATH } : {}) })
const summary = handled => `Jobs handled: ${handled}. Applied: ${counts.submitted}. Practice fills: ${counts.practice}. ` +
  `Needs you: ${counts.needsYou}. Failed: ${counts.failed}. Errors: ${counts.errors}.`

/** Batch mode: up to LAKSHYA_MAX_JOBS jobs, then exit (GitHub Actions). */
async function main() {
  if (!BASE || !KEY) { say('Cloud auto-apply is not set up (LAKSHYA_BACKEND_URL or LAKSHYA_WORKER_KEY missing). Nothing to do.'); return 0 }
  if (!checkSettings()) return 1
  say('Waking Lakshya…')
  if (!(await wakeUp())) { say('Lakshya did not respond within 3 minutes.'); return 1 }

  const browser = await launch()
  let handled = 0
  try {
    while (handled < MAX_JOBS) {
      const next = await api('/autoapply/next')
      if (next.status === 204) break
      if (!next.ok) { say('Lakshya returned an error when asked for the next job.'); counts.errors++; break }
      const task = await next.json()
      handled++
      await handle(browser, task)
    }
  } catch (e) {
    if (e instanceof StopRun || e instanceof Unreachable) { say(e.message); return 1 }
    throw e
  } finally {
    await browser.close().catch(() => {})
  }
  say('Done. ' + summary(handled))
  return 0
}

/**
 * Watch mode: stays running. Asks Lakshya for the next job with a long poll (held up to 50 s on the server), so a job
 * you approve is picked up within a second or two. Survives network drops and server restarts with growing waits
 * (5 s up to 5 min). Ctrl+C (or SIGTERM) finishes the current job, then stops; press it twice to stop at once.
 */
async function watch() {
  if (!checkSettings()) return 1
  let stopping = false
  const stop = () => {
    if (stopping) { say('Stopping now.'); process.exit(130) }
    stopping = true; say('Stopping after the current job… (press Ctrl+C again to stop now)')
  }
  process.on('SIGINT', stop); process.on('SIGTERM', stop)
  say(`Watching for approved jobs as "${WORKER}". Press Ctrl+C to stop.`)
  let browser = null, handled = 0, delay = 5000, lastProblem = ''
  const problem = text => { if (text !== lastProblem) { say(text); lastProblem = text } }
  try {
    while (!stopping) {
      let res
      try { res = await api('/autoapply/next?wait=' + LONG_POLL_SECONDS) }
      catch (e) {
        if (!(e instanceof Unreachable)) throw e
        problem(`${e.message} Trying again in ${Math.round(delay / 1000)} s.`)
        await sleep(delay); delay = Math.min(delay * 2, 300000); continue
      }
      if (res.status === 204) { delay = 5000; lastProblem = ''; continue }          // nothing yet: ask again
      if (!res.ok) { problem(`Lakshya answered ${res.status}. Trying again in ${Math.round(delay / 1000)} s.`); await sleep(delay); delay = Math.min(delay * 2, 300000); continue }
      delay = 5000; lastProblem = ''
      const task = await res.json()
      if (!browser || !browser.isConnected()) browser = await launch()           // started on the first job, restarted if it crashed
      handled++
      try { await handle(browser, task) }
      catch (e) { if (e instanceof Unreachable) { problem(e.message + ' The job will be retried.'); continue } throw e }
      say(summary(handled))
    }
  } catch (e) {
    if (e instanceof StopRun) { say(e.message); return 1 }
    throw e
  } finally {
    if (browser) await browser.close().catch(() => {})
  }
  say('Stopped. ' + summary(handled))
  return 0
}

(WATCH ? watch() : main()).then(code => process.exit(code), () => { say('The worker stopped because of an unexpected problem.'); process.exit(1) })
