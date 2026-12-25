/* Which company application systems Lakshya fills, and where each one keeps its application form.
 * One list for everything: the extension (background.js via importScripts, popup.html) and the cloud worker
 * (scripts/autoapply-worker/worker.mjs reads this file). Keep it in step with AutoApplyService.supported in the backend.
 *
 * These are the systems companies use for their own career pages. Their application forms are public and need no
 * login, so filling them is what an applicant does by hand. Job boards that forbid automation (LinkedIn, Naukri,
 * Indeed, Glassdoor and the like) are deliberately not here. */
(() => {
  const EXACT = [
    'boards.greenhouse.io', 'job-boards.greenhouse.io', // Greenhouse
    'jobs.lever.co', 'jobs.eu.lever.co',               // Lever
    'jobs.ashbyhq.com',                                // Ashby
    'apply.workable.com',                              // Workable
    'jobs.smartrecruiters.com',                        // SmartRecruiters
  ]
  /** Recruitee gives every company its own subdomain, e.g. acme.recruitee.com. */
  const recruitee = h => /^[a-z0-9-]+\.recruitee\.com$/.test(h)
  function supportedHost(host) {
    const h = String(host || '').toLowerCase()
    return EXACT.includes(h) || recruitee(h)
  }
  /**
   * The address of the application form for a job link. Each system shows the job description first and the form
   * on its own page; going straight to the form saves a click and makes the page predictable.
   *   Lever            /{company}/{id}            -> /{company}/{id}/apply
   *   Ashby            /{board}/{uuid}            -> /{board}/{uuid}/application
   *   Workable         /j/{code} or /{acct}/j/{code} -> .../apply/
   *   Recruitee        /o/{job}                   -> /o/{job}/c/new   (may then redirect to the company's own domain)
   *   SmartRecruiters  /{Company}/{id}-{slug}     -> same page with ?oga=true (opens the application)
   *   Greenhouse       the job page already holds the form.
   */
  function applicationUrl(raw) {
    const url = new URL(raw)
    const h = url.hostname.toLowerCase()
    const path = url.pathname.replace(/\/+$/, '')
    if (h.endsWith('lever.co')) { if (!/\/apply$/.test(path)) url.pathname = path + '/apply' }
    else if (h === 'jobs.ashbyhq.com') { if (/^\/[^/]+\/[0-9a-f-]{36}$/i.test(path)) url.pathname = path + '/application' }
    else if (h === 'apply.workable.com') { if (/\/j\/[a-z0-9]+$/i.test(path)) url.pathname = path + '/apply/' }
    else if (recruitee(h)) { if (/^\/o\/[^/]+$/.test(path)) url.pathname = path + '/c/new' }
    else if (h === 'jobs.smartrecruiters.com') { if (!path.startsWith('/oneclick-ui/')) url.searchParams.set('oga', 'true') }
    return url
  }
  /**
   * Recruitee forms are often served from the company's own careers domain after a redirect
   * (acme.recruitee.com/o/job/c/new -> careers.acme.com/o/job/c/new). Allowed only when the job link itself was on
   * recruitee.com and the page we landed on is a Recruitee application form path.
   */
  function allowedLanding(startHost, landedUrl) {
    let landed
    try { landed = new URL(landedUrl) } catch { return false }
    if (landed.protocol !== 'https:') return false
    const start = String(startHost || '').toLowerCase(), end = landed.hostname.toLowerCase()
    if (end === start || supportedHost(end)) return true
    return recruitee(start) && /^\/o\/[^/]+\/c\/new\/?$/.test(landed.pathname)
  }
  const NAMES = 'Greenhouse, Lever, Ashby, Workable, SmartRecruiters and Recruitee'
  globalThis.__lakshyaSites = { supportedHost, applicationUrl, allowedLanding, NAMES }
})()
