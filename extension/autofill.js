/* JobPilot form filler. Injected into Greenhouse / Lever application pages by background.js.
 * Fills only from the owner's saved profile and answer bank. Never answers demographic or consent questions,
 * never guesses dropdowns or radio buttons, never solves CAPTCHAs. Safe to inject more than once. */
(() => {
  if (globalThis.__jobpilot) return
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
    [/\b(current location|location|city|where are you based|based in)\b/, 'location'],
  ]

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
    if (el.id) { const l = document.querySelector(`label[for="${CSS.escape(el.id)}"]`); if (l) parts.push(l.innerText) }
    const aria = el.getAttribute('aria-label'); if (aria) parts.push(aria)
    const by = el.getAttribute('aria-labelledby')
    if (by) by.split(/\s+/).forEach(id => { const n = document.getElementById(id); if (n) parts.push(n.innerText) })
    if (!parts.length) parts.push(containerLabel(el))
    if (!tidy(parts)) { const wrap = el.closest('label'); if (wrap) parts.push(wrap.innerText) }
    if (!tidy(parts)) parts.push(el.getAttribute('placeholder') || '', el.name || '', el.id || '')
    return tidy(parts)
  }
  /** The question a radio/checkbox answers (not the option text next to it). */
  const questionOf = el => tidy([containerLabel(el)]) || labelOf(el)
  /** Searchable dropdowns (react-select etc.) look like text boxes but must never get free text. */
  const isCombobox = el => el.getAttribute('role') === 'combobox' || el.hasAttribute('aria-autocomplete') ||
    /select__input|react-select|select2|chosen/i.test((el.className || '') + ' ' + ((el.parentElement && el.parentElement.className) || ''))
  const required = (el, label) => el.required || el.getAttribute('aria-required') === 'true' || /\*|✱/.test(label)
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
    return [...document.querySelectorAll('iframe[src*="recaptcha/api2/bframe"], iframe[src*="recaptcha/api2/anchor"], iframe[src*="hcaptcha"], iframe[src*="turnstile"]')]
      .some(f => { const r = f.getBoundingClientRect(); return visible(f) && r.width > 40 && r.height > 40 })
  }
  function submitButton() {
    const form = document.querySelector('form#application-form, form#application_form, form[action*="apply"], form') || document
    const buttons = [...form.querySelectorAll('button, input[type=submit]')].filter(visible)
    return buttons.find(b => /submit application|submit/i.test(b.innerText || b.value || '')) ||
           buttons.find(b => (b.type || '').toLowerCase() === 'submit') || null
  }

  function fill(task, resume) {
    const f = task.fill || {}, answers = task.answers || []
    const out = { filled: [], unanswered: [], demographic: [], fieldsSeen: 0, captcha: false, canSubmit: false, resumeAttached: false }
    // Text-like fields
    for (const el of document.querySelectorAll('input, textarea')) {
      const type = (el.type || 'text').toLowerCase()
      if (!['text', 'email', 'tel', 'url', 'textarea', 'search', 'number'].includes(type) && el.tagName !== 'TEXTAREA') continue
      if (!visible(el) || el.disabled || el.readOnly) continue
      // Helper boxes of dropdown widgets (no id, name or label) and anything inside a combobox widget: never touched.
      if (!el.id && !el.name && !el.getAttribute('aria-label') && !el.getAttribute('aria-labelledby')) continue
      const ownLabel = (el.id && document.querySelector(`label[for="${CSS.escape(el.id)}"]`)) || el.getAttribute('aria-label') || el.getAttribute('aria-labelledby')
      const widget = el.closest('[class*="select"], [class*="combobox"], [class*="dropdown"]')
      if (!ownLabel && widget && widget.querySelector('[role="combobox"]') && el.getAttribute('role') !== 'combobox') continue
      out.fieldsSeen++
      const label = labelOf(el), req = required(el, label)
      if (el.value && el.value.trim()) continue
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
    for (const sel of document.querySelectorAll('select')) {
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
    for (const r of document.querySelectorAll('input[type=radio]')) if (r.name) groups.set(r.name, [...(groups.get(r.name) || []), r])
    for (const [, radios] of groups) {
      const q = questionOf(radios[0])
      if ((radios.some(r => r.required) || /\*|✱/.test(q)) && !radios.some(r => r.checked))
        out.unanswered.push(short((DEMOGRAPHIC.test(q) ? 'Demographic: ' : CONSENT.test(q) ? 'Consent: ' : '') + q))
    }
    const boxes = new Map()
    for (const c of document.querySelectorAll('input[type=checkbox]')) {
      const key = c.name || c.id || Math.random().toString(36)
      boxes.set(key, [...(boxes.get(key) || []), c])
    }
    for (const [, group] of boxes) {
      const q = questionOf(group[0])
      const req = group.some(c => c.required || c.getAttribute('aria-required') === 'true') || /\*|✱/.test(q)
      if (req && !group.some(c => c.checked))
        out.unanswered.push(short((DEMOGRAPHIC.test(q) ? 'Demographic: ' : CONSENT.test(q) ? 'Consent: ' : '') + q))
    }
    // Resume upload
    const files = [...document.querySelectorAll('input[type=file]')]
    for (const input of files) {
      const label = labelOf(input) + ' ' + (input.name || '') + ' ' + (input.id || '')
      const isResume = /resume|cv\b|curriculum/i.test(label), req = required(input, label)
      if (isResume && resume && resume.base64) {
        try {
          const dt = new DataTransfer(); dt.items.add(fileFrom(resume)); input.files = dt.files
          input.dispatchEvent(new Event('input', { bubbles: true })); input.dispatchEvent(new Event('change', { bubbles: true }))
          out.filled.push('Resume'); out.resumeAttached = true
        } catch (e) { if (req) out.unanswered.push('Resume upload') }
      } else if (req && !(input.files && input.files.length)) out.unanswered.push(short(isResume ? 'Resume (upload your PDF in JobPilot Profile)' : label))
    }
    out.unanswered = [...new Set(out.unanswered)]
    out.captcha = captchaVisible()
    out.canSubmit = !!submitButton()
    return out
  }
  function submit() { const b = submitButton(); if (!b) return false; b.click(); return true }
  function status() {
    const text = (document.body && document.body.innerText) || ''
    const confirmed = /thank(s| you) for (applying|your (application|interest))|application (has been |was )?(submitted|received)|we('|’)ve received your application|successfully (submitted|applied)/i
    const m = text.match(new RegExp('[^.\\n]*(' + confirmed.source + ')[^.\\n]*', 'i'))
    const errors = [...document.querySelectorAll('[aria-invalid="true"], .error, .error-message, .field-error, [class*="error"]')]
      .filter(e => visible(e) && (e.innerText || '').trim().length > 0 && (e.innerText || '').trim().length < 200)
      .map(e => short(e.innerText)).slice(0, 5)
    return { confirmation: m ? m[0].trim().slice(0, 300) : (/\/(confirmation|thanks|thank-you)\b/i.test(location.href) ? 'Confirmation page: ' + location.href : null),
             errors, captcha: captchaVisible() }
  }
  // _label/_rule are exposed for the automated filler tests only.
  globalThis.__jobpilot = { fill, submit, status, _label: labelOf, _rule: ruleValue, _answer: answerFor }
})()
