/* Lakshya auto-apply worker (Manifest V3 service worker).
 * Every 2 minutes, if enabled on this computer, asks the backend for the next approved job, opens its official
 * application page in a background tab, fills it from the answer bank, and then:
 *  - PRACTICE mode: leaves the filled tab for the owner to review and submit;
 *  - AUTO_SUBMIT mode: submits only when nothing needs the owner, then waits for the employer's confirmation.
 * Safety: after Submit is clicked it never retries automatically (no duplicate applications). */
const ALARM = 'lakshya-autoapply'
const ALLOWED = h => ['boards.greenhouse.io', 'job-boards.greenhouse.io', 'jobs.lever.co', 'jobs.eu.lever.co'].includes(h)
  || h === '127.0.0.1' || h === 'localhost' // local test pages served by your own machine only
const sleep = ms => new Promise(r => setTimeout(r, ms))

chrome.runtime.onInstalled.addListener(() => { chrome.alarms.clear('jobpilot-autoapply'); chrome.alarms.create(ALARM, { periodInMinutes: 2 }) }) // drops the pre-rename alarm
chrome.runtime.onStartup.addListener(() => chrome.alarms.create(ALARM, { periodInMinutes: 2 }))
chrome.alarms.onAlarm.addListener(a => { if (a.name === ALARM) void tick() })
chrome.runtime.onMessage.addListener((msg, _sender, reply) => {
  if (msg && msg.type === 'lakshya-run-now') { tick().then(() => reply({ ok: true })); return true }
  return false
})

async function tick() {
  const s = await chrome.storage.local.get(['backendUrl', 'deviceKey', 'autoApplyEnabled', 'busyUntil'])
  if (!s.autoApplyEnabled || !s.deviceKey || !s.backendUrl) return
  if (s.busyUntil && s.busyUntil > Date.now()) return
  await chrome.storage.local.set({ busyUntil: Date.now() + 8 * 60 * 1000 })
  try { await runOnce(s.backendUrl, s.deviceKey) }
  catch (e) { await log('Auto-apply error: ' + (e && e.message ? e.message : e)) }
  finally { await chrome.storage.local.set({ busyUntil: 0 }) }
}

async function log(text) { await chrome.storage.local.set({ lastRun: { at: Date.now(), text } }) }

async function api(base, key, path, options = {}) {
  const res = await fetch(base + '/api' + path, { ...options, credentials: 'omit', cache: 'no-store',
    headers: { Authorization: 'Bearer ' + key, ...(options.body ? { 'Content-Type': 'application/json' } : {}) } })
  if (res.status === 401) throw new Error('Device key rejected. Pair this computer again in Lakshya Settings.')
  return res
}
const report = (base, key, id, body) => api(base, key, '/autoapply/' + id + '/report', { method: 'POST', body: JSON.stringify(body) })

function waitForLoad(tabId, timeout = 45000) {
  return new Promise((resolve, reject) => {
    const timer = setTimeout(() => { chrome.tabs.onUpdated.removeListener(listener); reject(new Error('Page took too long to load')) }, timeout)
    const listener = (id, info) => { if (id === tabId && info.status === 'complete') { clearTimeout(timer); chrome.tabs.onUpdated.removeListener(listener); resolve() } }
    chrome.tabs.onUpdated.addListener(listener)
  })
}
async function inPage(tabId, fn, args = []) {
  await chrome.scripting.executeScript({ target: { tabId }, files: ['autofill.js'] })
  const [res] = await chrome.scripting.executeScript({ target: { tabId }, func: fn, args })
  return res ? res.result : null
}
function toBase64(buffer) {
  const bytes = new Uint8Array(buffer); let bin = ''
  for (let i = 0; i < bytes.length; i += 0x8000) bin += String.fromCharCode.apply(null, bytes.subarray(i, i + 0x8000))
  return btoa(bin)
}

async function runOnce(base, key) {
  const next = await api(base, key, '/autoapply/next')
  if (next.status === 204) { await log('Nothing waiting. Approved jobs on Greenhouse or Lever are applied to here.'); return }
  if (!next.ok) throw new Error('Backend returned HTTP ' + next.status)
  const task = await next.json()
  let url = new URL(task.url)
  if (url.protocol !== 'https:' && !['127.0.0.1', 'localhost'].includes(url.hostname)) throw new Error('Refusing non-https application page')
  if (!ALLOWED(url.hostname)) { await report(base, key, task.applicationId, { outcome: 'FAILED', message: 'Unsupported application site.' }); return }
  if (/lever\.co$/.test(url.hostname) && !/\/apply\/?$/.test(url.pathname)) url = new URL(url.pathname.replace(/\/?$/, '/apply'), url.origin)

  let resume = null
  if (task.resumeAvailable) {
    const r = await api(base, key, '/autoapply/resume?applicationId=' + encodeURIComponent(task.applicationId))
    if (r.ok) resume = { filename: task.resumeFilename || 'resume.pdf', base64: toBase64(await r.arrayBuffer()) }
  }
  const tab = await chrome.tabs.create({ url: url.href, active: false })
  try { await waitForLoad(tab.id) } catch (e) {
    await report(base, key, task.applicationId, { outcome: 'FAILED', message: e.message }); return
  }
  await sleep(3000) // let the application form render
  const lite = { fill: task.fill, answers: task.answers }
  const result = await inPage(tab.id, (t, r) => globalThis.__lakshya.fill(t, r), [lite, resume])
  const what = `${task.title} at ${task.company}`
  if (!result || result.fieldsSeen === 0) {
    await report(base, key, task.applicationId, { outcome: 'FAILED', message: 'Could not find the application form on the page.' })
    await log('No form found for ' + what); return
  }
  const summary = `Filled ${result.filled.length} field${result.filled.length === 1 ? '' : 's'}` +
    (result.resumeAttached ? ' and attached your résumé' + (task.resumeLabel ? ' "' + task.resumeLabel + '"' : '') : '') +
    (result.unanswered.length ? `. Still needs you: ${result.unanswered.join('; ')}` : '.')

  if (task.mode !== 'AUTO_SUBMIT') {
    await report(base, key, task.applicationId, { outcome: 'REVIEW', message: summary + ' Practice mode: check the open tab and press Submit yourself.' })
    await log('Practice: ' + what + '. ' + summary); return
  }
  if (result.captcha) {
    await report(base, key, task.applicationId, { outcome: 'NEEDS_YOU', message: 'The site shows a CAPTCHA. Finish it in the open tab.', unanswered: ['CAPTCHA check'] }); return
  }
  if (result.unanswered.length) {
    await report(base, key, task.applicationId, { outcome: 'NEEDS_YOU', message: summary, unanswered: result.unanswered }); return
  }
  if (!result.canSubmit) {
    await report(base, key, task.applicationId, { outcome: 'FAILED', message: 'Filled the form but could not find its Submit button.' }); return
  }

  // Point of no return: from here on, never report FAILED (that would allow a retry and a duplicate application).
  await inPage(tab.id, () => globalThis.__lakshya.submit())
  for (let waited = 0; waited < 30000; waited += 2500) {
    await sleep(2500)
    let st = null
    try { st = await inPage(tab.id, () => globalThis.__lakshya.status()) } catch { continue } // page navigating
    if (st && st.confirmation) {
      await report(base, key, task.applicationId, { outcome: 'SUBMITTED', message: summary, confirmation: st.confirmation })
      await log('Applied: ' + what)
      try { await chrome.tabs.remove(tab.id) } catch { /* already closed */ }
      return
    }
    if (st && (st.captcha || st.errors.length)) {
      await report(base, key, task.applicationId, { outcome: 'NEEDS_YOU', message: 'The form was not accepted. Check the open tab.',
        unanswered: st.captcha ? ['CAPTCHA check'] : st.errors }); return
    }
  }
  await report(base, key, task.applicationId, { outcome: 'NEEDS_YOU',
    message: 'Submit was pressed but no confirmation appeared. Check the open tab before trying again, so you do not apply twice.' })
}
