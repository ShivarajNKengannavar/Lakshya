/* Lakshya form filler. Injected into company application forms (Greenhouse, Lever, Ashby, Workable, SmartRecruiters,
 * Recruitee; see sites.js) by background.js and by the cloud worker.
 * Fills only from the owner's saved profile and answer bank. Never answers demographic or consent questions,
 * never guesses dropdowns, radio buttons or yes/no buttons, never solves CAPTCHAs. Safe to inject more than once. */
(() => {
  if (globalThis.__lakshya) return
  const DEMOGRAPHIC = /\b(gender|sex|race|racial|ethnic\w*|hispanic|latin[oax]|veteran|disabilit\w*|pronouns?|sexual orientation|transgender|religion|caste|date of birth|age range)\b/i
  const CONSENT = /\b(consent|privacy (policy|notice)|i agree|i acknowledge|terms|gdpr|data (processing|retention))\b/i
  const norm = s => (s || '').toLowerCase().replace(/[^a-z0-9+#.]+/g, ' ').replace(/\s+/g, ' ').trim()
  const short = s => (s || '').replace(/\s+/g, ' ').replace(/[*✱]/g, '').trim().slice(0, 110)

  const RULES = [
    [/\b(first name|given name|firstname|first_name|forename)\b/, 'firstName'],
    [/\b(last name|family name|surname|lastname|last_name)\b/, 'lastName'],
    [/\blinkedin\b/, 'linkedinUrl'],
    [/\bgithub\b/, 'githubUrl'],
    [/\b(portfolio|personal website|personal site|website|blog)\b/, 'portfolioUrl'],
    [/\be ?mail\b/, 'email'],
    [/\b(phone|mobile|telephone|contact number|whatsapp)\b/, 'phone'],
    [/\b(authori[sz]ed to work|work authori[sz]ation|right to work|eligib\w* to work|visa status|work permit)\b/, 'workAuthorization'],
    [/\b(notice period|start date|earliest start|available to start|availability|when can you start|joining date)\b/, 'noticePeriod'],
    [/\b(salary|compensation|ctc|pay expectations?|expected pay)\b/, 'expectedSalary'],
    [/\breloca\w*/, 'relocation'],
    [/\b(years of experience|years experience|how many years)\b/, 'yearsExperience'],
    [/\b(full name|your name|candidate name|legal name)\b/, 'fullName'],
    [/\b(country of residence|which country|what country|country)\b/, 'country'],
    [/\b(current location|location|city|where are you based|where do you live|based in)\b/, 'location'],
  ]

  /** querySelectorAll that also looks inside open shadow roots (web-component forms). */
  function deepAll(selector, root = document) {
    const out = [...root.querySelectorAll(selector)]
    for (const el of root.querySelectorAll('*')) if (el.shadowRoot) out.push(...deepAll(selector, el.shadowRoot))
    return out
  }
  const rootOf = el => (el.getRootNode && el.getRootNode()) || document
  const byId = (el, id) => { const r = rootOf(el); return (r.getElementById ? r.getElementById(id) : null) || document.getElementById(id) }
  const labelFor = el => el.id ? rootOf(el).querySelector(`label[for="${CSS.escape(el.id)}"]`) : null
  const visible = el => {
    if (!el.isConnected) return false
    const s = getComputedStyle(el), r = el.getBoundingClientRect()
    return s.display !== 'none' && s.visibility !== 'hidden' && (r.width > 0 || r.height > 0)
  }
  // The block that holds one question: Lever "li.application-question", Greenhouse ".field", fieldsets, etc.
  const QUESTION = '.application-question, .field, fieldset, [class*="question"], li'
  function containerLabel(el) {
    let node = el.parentElement
    for (let depth = 0; node && depth < 6; depth++, node = node.parentElement) {
      // Stop as soon as the block also holds other questions: its label would belong to someone else.
      const others = [...node.querySelectorAll('input, textarea, select')].filter(c =>
        c !== el && (c.type || '').toLowerCase() !== 'hidden' && !(el.name && c.name === el.name))
      if (others.length) return ''
      if (!node.matches || !node.matches(QUESTION)) continue
      const t = [...node.querySelectorAll('label, legend, .application-label, .label, .text')]
        .find(x => !x.contains(el) && (x.innerText || '').trim())
      if (t) return t.innerText
    }
    return ''
  }
  const tidy = parts => [...new Set(parts.map(p => (p || '').replace(/\s+/g, ' ').trim()).filter(Boolean))].join(' | ')
  function labelOf(el) {
    const parts = []
    const l = labelFor(el); if (l) parts.push(l.innerText)
    const aria = el.getAttribute('aria-label'); if (aria) parts.push(aria)
    const by = el.getAttribute('aria-labelledby')
    if (by) by.split(/\s+/).forEach(id => { const n = byId(el, id); if (n) parts.push(n.innerText) })
    if (!parts.length) parts.push(containerLabel(el))
    if (!tidy(parts)) { const wrap = el.closest('label'); if (wrap) parts.push(wrap.innerText) }
    if (!tidy(parts)) parts.push(el.getAttribute('placeholder') || '', el.name || '', el.id || '')
    return tidy(parts)
  }
  /** The text that labels a group of options: aria-labelledby, aria-label or its legend. */
  function groupLabel(group) {
    const by = group.getAttribute('aria-labelledby')
    if (by) { const t = tidy(by.split(/\s+/).map(id => { const n = byId(group, id); return n ? n.innerText : '' })); if (t) return t }
    const aria = group.getAttribute('aria-label'); if (aria && aria.trim()) return tidy([aria])
    const legend = group.querySelector(':scope > legend'); if (legend && legend.innerText.trim()) return tidy([legend.innerText])
    return ''
  }
  /** The question a radio/checkbox answers (not the option text next to it, such as "Yes" or "EU citizenship"). */
  function questionOf(el) {
    const option = ['radio', 'checkbox'].includes((el.type || '').toLowerCase())
    const group = option && el.closest('[role="radiogroup"], [role="group"], fieldset')
    return (group && groupLabel(group)) || tidy([containerLabel(el)]) || labelOf(el)
  }
  /** The label above a block (for button groups): the nearest label/legend/heading that does not sit inside it. */
  function blockLabel(block) {
    const own = groupLabel(block); if (own) return { text: own, el: null }
    let node = block.parentElement
    for (let depth = 0; node && depth < 4; depth++, node = node.parentElement) {
      const t = [...node.querySelectorAll('label, legend, [class*="label"], [class*="question"], h3, h4')]
        .find(x => !x.contains(block) && !block.contains(x) && (x.innerText || '').trim())
      if (t) return { text: tidy([t.innerText]), el: t }
    }
    return { text: '', el: null }
  }
  /** Some forms mark required questions only with a CSS class on the label (Ashby: "_required_…"). */
  const classRequired = el => !!el && /(^|[\s_-])required/i.test(typeof el.className === 'string' ? el.className : '')
  /** Searchable dropdowns (react-select etc.) look like text boxes but must never get free text. */
  const isCombobox = el => el.getAttribute('role') === 'combobox' || el.hasAttribute('aria-autocomplete') ||
    /select__input|react-select|select2|chosen/i.test((el.className || '') + ' ' + ((el.parentElement && el.parentElement.className) || ''))
  const required = (el, label) => el.required || el.getAttribute('aria-required') === 'true' || /\*|✱/.test(label) || classRequired(labelFor(el))
  function setValue(el, value) {
    const proto = el instanceof HTMLTextAreaElement ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype
    const setter = Object.getOwnPropertyDescriptor(proto, 'value')?.set
    el.focus()
    if (setter) setter.call(el, value); else el.value = value
    el.dispatchEvent(new Event('input', { bubbles: true }))
    el.dispatchEvent(new Event('change', { bubbles: true }))
    el.dispatchEvent(new Event('blur', { bubbles: true }))
  }
  const NOT_PERSONAL = /\b(pronunc\w*|pronounce|phonetic|nickname|preferred name|name you d prefer|referr\w* name|manager s name|company name|school name)\b/
  function ruleValue(label, fill) {
    const n = norm(label)
    if (NOT_PERSONAL.test(n)) return null
    for (const [re, key] of RULES) {
      if (re.test(n)) {
        if (key === 'country' && /\b(nationality|citizen\w*|passport)\b/.test(n)) return null
        if (key === 'portfolioUrl') return fill.portfolioUrl || fill.githubUrl || ''
        return fill[key] || ''
      }
    }
    if (/(^|\| )name( \||$)/.test(n.replace(/\s*\|\s*/g, ' | '))) return fill.fullName || ''
    return null
  }
  function answerFor(label, answers) {
    const n = ' ' + norm(label) + ' '
    let best = null, score = 0
    for (const a of answers || []) {
      let hits = (a.keywords || '').split(',').map(k => norm(k)).filter(k => k.length >= 3 && n.includes(' ' + k)).length
      if (norm(a.question).length >= 6 && n.includes(norm(a.question))) hits += 3
      if (hits > score) { score = hits; best = a }
    }
    return best ? best.answer : null
  }
  function fileFrom(resume) {
    const bytes = Uint8Array.from(atob(resume.base64), c => c.charCodeAt(0))
    return new File([bytes], resume.filename || 'resume.pdf', { type: 'application/pdf' })
  }
  function captchaVisible() {
    return deepAll('iframe[src*="recaptcha/api2/bframe"], iframe[src*="recaptcha/api2/anchor"], iframe[src*="recaptcha/enterprise/bframe"], iframe[src*="hcaptcha"], iframe[src*="turnstile"], iframe[src*="captcha-delivery.com"], iframe[src*="recruiteecdn.com/captcha"]')
      .some(f => { const r = f.getBoundingClientRect(); return visible(f) && r.width > 40 && r.height > 40 })
  }
  // The button that sends the application, by its wording, most specific first. No "any type=submit button" fallback:
  // forms also have submit-type buttons for uploads and side panels (Ashby "Upload file", Recruitee "Write it here
  // instead"), and pressing one of those must never count as applying.
  const SUBMIT_TEXT = [/^submit (your |my |the )?application$/i, /^send (your |my |the )?application$/i, /^submit$/i, /^send$/i,
    /^(submit|send|complete) (your |my )?(application|candidacy|profile)\b/i, /^apply$/i]
  const NOT_SUBMIT = /upload|import|autofill|auto-fill|write it here|cookie|accept|reject|decline|settings|indeed|xing|linkedin|google|dropbox|share|next|continue|back|clear|add|remove|replace|sign in|log in|search/i
  const buttonText = b => (b.innerText || b.value || b.getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim()
  // allowDisabled: forms disable Submit for a moment while a file uploads (Workable), so the button counts as found;
  // submit() and submitReady() only accept it once it is enabled.
  function submitButton(allowDisabled = false) {
    const enabled = b => !b.disabled && b.getAttribute('aria-disabled') !== 'true'
    const buttons = deepAll('button, input[type=submit], [role="button"]').filter(b => visible(b) && (allowDisabled || enabled(b)))
    // Prefer a button inside the form that holds the application (it has an email or file field).
    const inApplication = b => { const f = b.closest('form'); return !!(f && f.querySelector('input[type=email], input[type=file]')) }
    for (const re of SUBMIT_TEXT) {
      const hits = buttons.filter(b => { const t = buttonText(b); return t.length < 45 && re.test(t) && !NOT_SUBMIT.test(t) })
        .filter(b => re.source !== '^apply$' || ((b.type || '').toLowerCase() === 'submit' && inApplication(b))) // a bare "Apply" only as the form's own submit
      if (!hits.length) continue
      const best = hits.filter(inApplication)
      return (best.length ? best : hits)[(best.length ? best : hits).length - 1] // the form's own button comes last on the page
    }
    return null
  }
  /** Close a cookie banner, preferring "reject"/"necessary only". Only elements that are clearly cookie banners
   *  (they mention cookies and hold no application fields) are touched; application consents are never clicked.
   *  Used by the cloud worker, whose browser starts fresh for every job. Returns the button text, or null. */
  function dismissCookies() {
    const banners = deepAll('#onetrust-banner-sdk, #CybotCookiebotDialog, #usercentrics-root, [id*="cookie" i], [class*="cookie" i], [aria-label*="cookie" i], [role="dialog"], [role="alertdialog"]')
      .filter(b => visible(b) && /cookie/i.test((b.innerText || '') + ' ' + (b.getAttribute('aria-label') || '')) &&
        !b.querySelector('input[type=email], input[type=file], input[type=tel], textarea'))
    for (const banner of banners) {
      const buttons = [...banner.querySelectorAll('button, [role="button"]')].filter(visible)
      const pick = buttons.find(b => /^(reject|decline|deny|refuse)( all| non-essential| optional| additional)?( cookies)?$|^(only |use )?(necessary|essential)( cookies)?( only)?$|^continue without accepting$/i.test(buttonText(b)))
        || buttons.find(b => /^(accept|allow|agree)( all)?( cookies)?$|^got it$|^ok$/i.test(buttonText(b)))
      if (pick) { pick.click(); return buttonText(pick) }
    }
    return null
  }

  /** Short text around a field (its own block only), e.g. "Autofill from resume" next to a parser upload box. */
  function nearText(el) {
    let node = el.parentElement
    for (let depth = 0; node && depth < 3; depth++, node = node.parentElement) {
      if ([...node.querySelectorAll('input, textarea, select')].some(c => c !== el && (c.type || '').toLowerCase() !== 'hidden')) break
      const t = (node.innerText || '').replace(/\s+/g, ' ').trim()
      if (t) return t.slice(0, 300)
    }
    return ''
  }

  function fill(task, resume) {
    const f = task.fill || {}, answers = task.answers || []
    const out = { filled: [], unanswered: [], demographic: [], fieldsSeen: 0, captcha: false, canSubmit: false, resumeAttached: false }
    // Text-like fields
    for (const el of deepAll('input, textarea')) {
      const type = (el.type || 'text').toLowerCase()
      if (!['text', 'email', 'tel', 'url', 'textarea', 'search', 'number'].includes(type) && el.tagName !== 'TEXTAREA') continue
      if (!visible(el) || el.disabled || el.readOnly) continue
      // Boxes hidden from people (aria-hidden) are internal parts of another control, e.g. the city/country boxes behind
      // Workable's address field; typing into them duplicates the answer.
      if (el.closest('[aria-hidden="true"]')) continue
      // Helper boxes of dropdown widgets (no id, name or label) and anything inside a combobox widget: never touched.
      if (!el.id && !el.name && !el.getAttribute('aria-label') && !el.getAttribute('aria-labelledby')) continue
      const ownLabel = labelFor(el) || el.getAttribute('aria-label') || el.getAttribute('aria-labelledby')
      const widget = el.closest('[class*="select"], [class*="combobox"], [class*="dropdown"]')
      if (!ownLabel && widget && widget.querySelector('[role="combobox"]') && el.getAttribute('role') !== 'combobox') continue
      out.fieldsSeen++
      const label = labelOf(el), req = required(el, label)
      // A phone box that holds only the country dial code (Recruitee shows "+31") has not been answered yet.
      const dialCodeOnly = type === 'tel' && /^\+?\d{1,4}$/.test((el.value || '').trim())
      if (el.value && el.value.trim() && !dialCodeOnly) continue
      if (isCombobox(el)) { // never typed into; a required one goes back to the owner
        const q = questionOf(el)
        if (DEMOGRAPHIC.test(q)) out.demographic.push(short(q)); else if (req || required(el, q)) out.unanswered.push(short(q))
        continue
      }
      if (DEMOGRAPHIC.test(label)) { if (req) out.unanswered.push(short(label)); else out.demographic.push(short(label)); continue }
      let value = ruleValue(label, f)
      if (value === null || value === '') value = answerFor(label, answers)
      if (value) { setValue(el, value); out.filled.push(short(label)) }
      else if (req) out.unanswered.push(short(label))
    }
    // Country selects (e.g. phone country) are the only dropdowns filled; everything else is left to the owner.
    for (const sel of deepAll('select')) {
      if (!visible(sel) && !sel.closest('[class*="select"]')) continue
      out.fieldsSeen++
      const label = labelOf(sel), req = required(sel, label)
      if (sel.value && sel.selectedIndex > 0) continue
      if (!DEMOGRAPHIC.test(label) && /\bcountry\b/i.test(label) && !/nationality|citizenship/i.test(label) && f.country) {
        const option = [...sel.options].find(o => norm(o.text).startsWith(norm(f.country)))
        if (option) { sel.value = option.value; sel.dispatchEvent(new Event('change', { bubbles: true })); out.filled.push(short(label)); continue }
      }
      if (req) out.unanswered.push(short(label))
    }
    // Radio groups and required checkboxes: never guessed.
    const groups = new Map()
    for (const r of deepAll('input[type=radio]')) if (r.name) groups.set(r.name, [...(groups.get(r.name) || []), r])
    for (const [, radios] of groups) {
      const q = questionOf(radios[0])
      if ((radios.some(r => r.required) || /\*|✱/.test(q)) && !radios.some(r => r.checked))
        out.unanswered.push(short((DEMOGRAPHIC.test(q) ? 'Demographic: ' : CONSENT.test(q) ? 'Consent: ' : '') + q))
    }
    const boxes = new Map()
    for (const c of deepAll('input[type=checkbox]')) {
      const key = c.name || c.id || Math.random().toString(36)
      boxes.set(key, [...(boxes.get(key) || []), c])
    }
    for (const [, group] of boxes) {
      const q = questionOf(group[0]), own = labelOf(group[0]) // own: the long privacy text next to a consent box
      const req = group.some(c => c.required || c.getAttribute('aria-required') === 'true') || /\*|✱/.test(q)
      if (req && !group.some(c => c.checked))
        out.unanswered.push(short((DEMOGRAPHIC.test(q + ' ' + own) ? 'Demographic: ' : CONSENT.test(q + ' ' + own) ? 'Consent: ' : '') + q))
    }
    // Yes/No made of buttons (Ashby): never pressed by Lakshya; a required one that has no answer goes back to the owner.
    for (const g of deepAll('[role="group"], [role="radiogroup"]')) {
      const options = [...g.querySelectorAll('button[aria-pressed], button[aria-checked], [role="radio"]:not(input)')]
      if (options.length < 2 || g.querySelector('input[type=radio]') || !visible(g)) continue // real radios are handled above
      out.fieldsSeen++
      if (options.some(o => o.getAttribute('aria-pressed') === 'true' || o.getAttribute('aria-checked') === 'true')) continue
      const q = blockLabel(g)
      if (g.getAttribute('aria-required') === 'true' || /\*|✱/.test(q.text) || classRequired(q.el))
        out.unanswered.push(short((DEMOGRAPHIC.test(q.text) ? 'Demographic: ' : CONSENT.test(q.text) ? 'Consent: ' : '') + (q.text || 'A yes/no question')))
    }
    // Résumé upload: exactly one file field gets it. File fields are often hidden behind a custom "Upload" button, so
    // visibility is not required. Skipped: photo-only fields, and "autofill from résumé"/"import" boxes that would
    // re-parse the file and overwrite the answers already filled.
    const files = deepAll('input[type=file]').filter(i => !i.disabled).map(input => {
      const label = labelOf(input) + ' ' + (input.name || '') + ' ' + (input.id || '')
      return { input, label, near: nearText(input), req: required(input, label) }
    })
    const takesDocuments = i => { const a = (i.accept || '').toLowerCase(); return !a || /pdf|\.docx?|msword|officedocument/.test(a) }
    const RESUME = /r[eé]sum[eé]|\bcv\b|curriculum/i, PARSER = /autofill|auto-fill|import|parse|pre-?fill/i
    const resumeField = files.filter(f => RESUME.test(f.label) && takesDocuments(f.input) && !PARSER.test(f.label + ' ' + f.near))
      .sort((a, b) => b.req - a.req)[0] || null
    for (const f of files) {
      if (f === resumeField) {
        if (resume && resume.base64) {
          try {
            const dt = new DataTransfer(); dt.items.add(fileFrom(resume)); f.input.files = dt.files
            f.input.dispatchEvent(new Event('input', { bubbles: true })); f.input.dispatchEvent(new Event('change', { bubbles: true }))
            out.filled.push('Resume'); out.resumeAttached = true
          } catch (e) { if (f.req) out.unanswered.push('Resume upload') }
        } else if (f.req) out.unanswered.push('Resume (upload your PDF in Lakshya Profile)')
      } else if (f.req && !(f.input.files && f.input.files.length)) out.unanswered.push(short(RESUME.test(f.label) ? 'Resume upload' : f.label))
    }
    out.unanswered = [...new Set(out.unanswered)]
    out.captcha = captchaVisible()
    const button = submitButton(true)
    out.canSubmit = !!button
    out.submitText = button ? buttonText(button).slice(0, 40) : null
    return out
  }
  function submit() { const b = submitButton(); if (!b) return false; b.click(); return true }
  /** True once the application's Submit button can be pressed (e.g. after the résumé finished uploading). */
  const submitReady = () => !!submitButton()
  function status() {
    const text = (document.body && document.body.innerText) || ''
    const confirmed = /thank(s| you) for (applying|your (application|interest|candidacy))|(your )?application (has been |was )?(successfully )?(submitted|received|sent)|we('|’)ve received your application|we have received your application|successfully (submitted|applied|sent)/i
    const m = text.match(new RegExp('[^.\\n]*(' + confirmed.source + ')[^.\\n]*', 'i'))
    const errors = [...document.querySelectorAll('[aria-invalid="true"], .error, .error-message, .field-error, [class*="error"]')]
      .filter(e => visible(e) && (e.innerText || '').trim().length > 0 && (e.innerText || '').trim().length < 200)
      .map(e => short(e.innerText)).slice(0, 5)
    return { confirmation: m ? m[0].trim().slice(0, 300) : (/\/(confirmation|thanks|thank-you)\b/i.test(location.href) ? 'Confirmation page: ' + location.href : null),
             errors, captcha: captchaVisible() }
  }
  // _label/_rule are exposed for the automated filler tests only.
  globalThis.__lakshya = { fill, submit, submitReady, status, dismissCookies, _label: labelOf, _rule: ruleValue, _answer: answerFor, _question: questionOf }
})()
