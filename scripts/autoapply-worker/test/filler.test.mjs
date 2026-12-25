// Tests for the shared form filler (extension/autofill.js) and the site rules (extension/sites.js).
// Local HTML only: each fixture copies the markup patterns of a real application system (checked against live forms
// in December 2026), so no real site is contacted and nothing is ever submitted anywhere.
// Run: cd scripts/autoapply-worker && npm ci && npm test   (uses CHROME_PATH, or Playwright's Chromium if installed)
import { test, before, after } from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { dirname, join } from 'node:path'
import vm from 'node:vm'
import { chromium } from 'playwright-core'

const here = dirname(fileURLToPath(import.meta.url))
const ext = join(here, '..', '..', '..', 'extension')
const FILLER = readFileSync(join(ext, 'autofill.js'), 'utf8')
vm.runInThisContext(readFileSync(join(ext, 'sites.js'), 'utf8'))
const { supportedHost, applicationUrl, allowedLanding } = globalThis.__lakshyaSites

const FILL = { firstName: 'Test', lastName: 'Applicant', fullName: 'Test Applicant', email: 'test@example.com', phone: '+91 90000 00000',
  location: 'Bengaluru, India', country: 'India', linkedinUrl: 'https://www.linkedin.com/in/test', githubUrl: 'https://github.com/test',
  portfolioUrl: '', workAuthorization: '', noticePeriod: '30 days', expectedSalary: '', relocation: '', yearsExperience: '2' }
const RESUME = { filename: 'Test.pdf', base64: Buffer.from('%PDF-1.4\n%%EOF').toString('base64') }

let browser
before(async () => { browser = await chromium.launch({ headless: true, ...(process.env.CHROME_PATH ? { executablePath: process.env.CHROME_PATH } : {}) }) })
after(async () => { await browser?.close() })

async function page(html) {
  const p = await browser.newPage()
  await p.setContent(`<!doctype html><html><body>${html}</body></html>`)
  await p.evaluate(FILLER)
  return p
}
const fill = (p, answers = []) => p.evaluate(([f, a, r]) => globalThis.__lakshya.fill({ fill: f, answers: a }, r), [FILL, answers, RESUME])
const value = (p, sel) => p.$eval(sel, el => el.value)
const fileCount = (p, sel) => p.$eval(sel, el => (el.files ? el.files.length : 0))

// ---------- site rules ----------
test('supported hosts: the six application systems only', () => {
  for (const h of ['boards.greenhouse.io', 'job-boards.greenhouse.io', 'jobs.lever.co', 'jobs.eu.lever.co', 'jobs.ashbyhq.com',
    'apply.workable.com', 'jobs.smartrecruiters.com', 'acme.recruitee.com']) assert.ok(supportedHost(h), h)
  for (const h of ['www.linkedin.com', 'www.naukri.com', 'in.indeed.com', 'recruitee.com', 'evil.com', 'a.b.recruitee.com', 'ashbyhq.com.evil.com'])
    assert.ok(!supportedHost(h), h)
})
test('application form addresses', () => {
  const cases = [
    ['https://jobs.lever.co/acme/1234', 'https://jobs.lever.co/acme/1234/apply'],
    ['https://jobs.lever.co/acme/1234/apply', 'https://jobs.lever.co/acme/1234/apply'],
    ['https://jobs.ashbyhq.com/linear/d3bc1ced-3ce4-4086-a050-555055dbb1ff', 'https://jobs.ashbyhq.com/linear/d3bc1ced-3ce4-4086-a050-555055dbb1ff/application'],
    ['https://jobs.ashbyhq.com/linear/d3bc1ced-3ce4-4086-a050-555055dbb1ff/application', 'https://jobs.ashbyhq.com/linear/d3bc1ced-3ce4-4086-a050-555055dbb1ff/application'],
    ['https://apply.workable.com/j/DF694D45CA', 'https://apply.workable.com/j/DF694D45CA/apply/'],
    ['https://apply.workable.com/blueground/j/DF694D45CA/', 'https://apply.workable.com/blueground/j/DF694D45CA/apply/'],
    ['https://apply.workable.com/j/DF694D45CA/apply', 'https://apply.workable.com/j/DF694D45CA/apply'],
    ['https://acme.recruitee.com/o/backend-engineer', 'https://acme.recruitee.com/o/backend-engineer/c/new'],
    ['https://jobs.smartrecruiters.com/BoschGroup/744000168972879-project-assistant', 'https://jobs.smartrecruiters.com/BoschGroup/744000168972879-project-assistant?oga=true'],
    ['https://job-boards.greenhouse.io/gitlab/jobs/8985068002', 'https://job-boards.greenhouse.io/gitlab/jobs/8985068002'],
  ]
  for (const [from, to] of cases) assert.equal(applicationUrl(from).href, to, from)
})
test('landing check: Recruitee may move to the company domain, others may not leave their site', () => {
  assert.ok(allowedLanding('acme.recruitee.com', 'https://careers.acme.com/o/backend-engineer/c/new'))
  assert.ok(!allowedLanding('acme.recruitee.com', 'https://careers.acme.com/positions/backend-engineer'))
  assert.ok(allowedLanding('apply.workable.com', 'https://apply.workable.com/blueground/j/X/apply/'))
  assert.ok(!allowedLanding('jobs.ashbyhq.com', 'https://www.acme.com/careers'))
  assert.ok(!allowedLanding('acme.recruitee.com', 'http://careers.acme.com/o/x/c/new'))
})

// ---------- Ashby ----------
const ASHBY = `
<div class="autofill"><p>Autofill from resume</p><p>Upload your resume here to autofill key application fields.</p>
  <input type="file"><button type="submit">Upload file</button></div>
<form>
 <div class="_fieldEntry"><label class="_heading _required_f7cvd_91" for="_systemfield_name">Name</label><input id="_systemfield_name" name="_systemfield_name" required></div>
 <div class="_fieldEntry"><label class="_heading _required_f7cvd_91" for="_systemfield_email">Email</label><input id="_systemfield_email" type="email" required></div>
 <div class="_fieldEntry"><label class="_heading _required_f7cvd_91" for="_systemfield_resume">Resume</label>
   <div><input type="file" id="_systemfield_resume" required accept="application/pdf,.pdf,image/*"><button type="submit">Upload File</button></div></div>
 <div class="_fieldEntry"><label class="_heading _required_f7cvd_91" for="q1">Are you based in a EU or equivalent timezone?</label>
   <div role="group"><button type="button" aria-pressed="false">Yes</button><button type="button" aria-pressed="false">No</button><input type="checkbox" name="q1" tabindex="-1"></div></div>
 <div class="_fieldEntry"><label class="_heading _required_f7cvd_91" for="q2">What country are you based in?</label><input id="q2" name="q2" required></div>
 <button type="submit">Submit Application</button>
</form>`
test('Ashby: one Name field, résumé in the right box, yes/no buttons left for the owner, real Submit found', async () => {
  const p = await page(ASHBY)
  const r = await fill(p)
  assert.equal(await value(p, '#_systemfield_name'), 'Test Applicant')
  assert.equal(await value(p, '#q2'), 'India')
  assert.equal(await fileCount(p, '#_systemfield_resume'), 1)
  assert.equal(await fileCount(p, '.autofill input'), 0, 'the autofill box must not get the résumé (it would overwrite answers)')
  assert.ok(r.unanswered.includes('Are you based in a EU or equivalent timezone?'))
  assert.equal(await p.$$eval('button[aria-pressed="true"]', b => b.length), 0, 'never presses a yes/no answer')
  assert.equal(r.submitText, 'Submit Application')
  await p.close()
})

// ---------- Workable ----------
const WORKABLE = `
<form>
 <div><label><span><strong>*</strong><span id="fn_label">First name</span></span><input id="firstname" name="firstname" aria-labelledby="fn_label" required></label></div>
 <div><label><span><strong>*</strong><span id="ln_label">Last name</span></span><input id="lastname" name="lastname" aria-labelledby="ln_label" required></label></div>
 <div><label><span><strong>*</strong><span id="em_label">Email</span></span><input id="email" name="email" type="email" aria-labelledby="em_label" required></label></div>
 <div><label><span id="address_label">Address (Optional)</span><input id="address" name="address" aria-labelledby="address_label" value="Bengaluru, India"></label>
   <label><input id="city" name="city" aria-hidden="true" tabindex="-1"></label><label><input id="country" name="country" aria-hidden="true" tabindex="-1"></label></div>
 <div><span>Photo (Optional)</span><input type="file" id="photo" accept=".jpg,.jpeg,.png,image/png"></div>
 <div><span><strong>*</strong> Resume</span><input type="file" id="cv" required accept=".pdf,.doc,.docx,application/pdf"></div>
 <div><span id="q_label"><strong>*</strong> Do you have a valid driver's license?</span>
   <fieldset role="radiogroup" aria-labelledby="q_label">
     <div role="radio" aria-checked="false"><label><input type="radio" name="QA_1" value="true" required aria-hidden="true"><span>YES</span></label></div>
     <div role="radio" aria-checked="false"><label><input type="radio" name="QA_1" value="false" required aria-hidden="true"><span>NO</span></label></div>
   </fieldset></div>
 <button type="submit" id="go">Submit application</button>
</form>
<script>
  // Like Workable: Submit is disabled while the résumé uploads.
  document.getElementById('cv').addEventListener('change', () => { const b = document.getElementById('go'); b.disabled = true; setTimeout(() => { b.disabled = false }, 400) })
</script>`
test('Workable: real radio question text, photo box skipped, hidden address parts untouched, waits for upload', async () => {
  const p = await page(WORKABLE)
  const r = await fill(p)
  assert.equal(await value(p, '#firstname'), 'Test')
  assert.equal(await value(p, '#lastname'), 'Applicant')
  assert.equal(await value(p, '#city'), '', 'aria-hidden parts of the address widget are never typed into')
  assert.equal(await value(p, '#country'), '')
  assert.equal(await fileCount(p, '#cv'), 1)
  assert.equal(await fileCount(p, '#photo'), 0, 'a photo-only box never gets the résumé')
  assert.ok(r.unanswered.some(q => q.includes("Do you have a valid driver's license?")), r.unanswered.join(' / '))
  assert.ok(!r.unanswered.includes('NO'), 'the option text is not the question')
  assert.equal(r.canSubmit, true, 'Submit counts as found while it is disabled for the upload')
  assert.equal(await p.evaluate(() => globalThis.__lakshya.submitReady()), false)
  await p.waitForTimeout(600)
  assert.equal(await p.evaluate(() => globalThis.__lakshya.submitReady()), true)
  await p.close()
})

// ---------- Recruitee ----------
const RECRUITEE = `
<form>
 <label for="n">Full name <span>*</span></label><input id="n" name="candidate.name" required>
 <label for="e">Email address <span>*</span></label><input id="e" name="candidate.email" type="email" required>
 <label for="t">Phone number <span>*</span></label><input id="t" name="candidate.phone" type="tel" value="+31" required>
 <label for="cv">CV or resume <span>*</span></label><input id="cv" name="candidate.cv" type="file" required>
 <label for="cl">Cover letter</label><input id="cl" name="candidate.coverLetterFile" type="file">
 <button type="submit">Write it here instead</button>
 <fieldset><legend>Do you have EU citizenship or a valid work permit? <span>*</span></legend>
   <div><input type="radio" id="r1" name="q7" value="EU citizenship" required><label for="r1">EU citizenship</label></div>
   <div><input type="radio" id="r2" name="q7" value="Valid work permit" required><label for="r2">Valid work permit</label></div></fieldset>
 <section><fieldset><legend>Your personal data</legend>
   <input type="checkbox" name="candidate.agreements.0.consent" aria-labelledby="ct" required>
   <div id="ct">We value your privacy. I hereby provide my consent to retain my personal data.</div></fieldset></section>
 <button type="submit">Send</button>
</form>`
test('Recruitee: dial-code phone filled, legend question, consent never ticked, Send (not "Write it here")', async () => {
  const p = await page(RECRUITEE)
  const r = await fill(p)
  assert.equal(await value(p, '#n'), 'Test Applicant')
  assert.equal(await value(p, '#t'), '+91 90000 00000', 'a box holding only "+31" is still unanswered')
  assert.equal(await fileCount(p, '#cv'), 1)
  assert.equal(await fileCount(p, '#cl'), 0)
  assert.ok(r.unanswered.some(q => q.startsWith('Do you have EU citizenship')), r.unanswered.join(' / '))
  assert.ok(r.unanswered.includes('Consent: Your personal data'), r.unanswered.join(' / '))
  assert.equal(await p.$eval('input[type=checkbox]', c => c.checked), false)
  assert.equal(r.submitText, 'Send')
  await p.close()
})

// ---------- Greenhouse / Lever patterns still work ----------
test('Greenhouse-style form: first and last name, no Submit guess from other submit-type buttons', async () => {
  const p = await page(`<form id="application-form">
    <div class="field"><label for="first_name">First Name *</label><input id="first_name" required></div>
    <div class="field"><label for="last_name">Last Name *</label><input id="last_name" required></div>
    <div class="field"><label for="email">Email *</label><input id="email" type="email" required></div>
    <div class="field"><label for="gender">Gender</label><select id="gender"><option></option><option>Female</option></select></div>
    <button type="submit">Upload</button></form>`)
  const r = await fill(p)
  assert.equal(await value(p, '#first_name'), 'Test')
  assert.equal(await value(p, '#last_name'), 'Applicant')
  assert.equal(r.canSubmit, false, 'an "Upload" button is never taken for Submit')
  await p.close()
})

// ---------- CAPTCHA / bot checks ----------
test('a bot-check page (DataDome, as SmartRecruiters shows) reports a CAPTCHA and no form', async () => {
  const p = await page(`<iframe src="https://geo.captcha-delivery.com/captcha/?initialCid=x" style="width:400px;height:400px;border:0"></iframe>`)
  const r = await fill(p)
  assert.equal(r.fieldsSeen, 0)
  assert.equal(r.captcha, true)
  await p.close()
})

// ---------- confirmations ----------
test('confirmation wording of each system is recognised', async () => {
  const texts = ['Thanks for applying to Linear!', 'Application submitted', 'Your application has been sent', 'Thank you for applying.',
    'Your application was successfully submitted.', 'We have received your application', 'Thank you for your application', 'Thank you for your interest in Acme']
  for (const t of texts) {
    const p = await page(`<h1>${t}</h1>`)
    const st = await p.evaluate(() => globalThis.__lakshya.status())
    assert.ok(st.confirmation, t)
    await p.close()
  }
  const p = await page('<h1>Submit your application</h1><p>Please complete all fields.</p>')
  assert.equal((await p.evaluate(() => globalThis.__lakshya.status())).confirmation, null, 'a form heading is not a confirmation')
  await p.close()
})

test('cookie banner: "reject" preferred, application consents never clicked', async () => {
  const p = await page(`<div id="onetrust-banner-sdk"><p>We use cookies to improve your experience.</p><button>Accept all</button><button>Reject all</button></div>
    <form><input type="email" id="e"><label><input type="checkbox" id="agree" required> I agree to the privacy policy</label><button>Accept</button></form>`)
  assert.equal(await p.evaluate(() => globalThis.__lakshya.dismissCookies()), 'Reject all')
  assert.equal(await p.$eval('#agree', c => c.checked), false)
  await p.close()
})
