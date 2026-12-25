/* Lakshya Assisted Apply. Runs on user click only. No submission code. */
const site = document.getElementById('site')
const fillButton = document.getElementById('fill')
const result = document.getElementById('result')
const backendInput = document.getElementById('backend-url')
const keyInput = document.getElementById('extension-key')
const DEFAULT_BACKEND = 'http://127.0.0.1:8080'
// Supported company application systems (sites.js), plus Recruitee forms served from a company's own careers domain
// (they keep Recruitee's /o/{job}/c/new address). Opening this popup gives access to the current tab only.
const allowedPage = url => globalThis.__lakshyaSites.supportedHost(url.hostname) || /^\/o\/[^/]+\/c\/new\/?$/.test(url.pathname)
let targetTab = null

// Backend URL is not secret: remember it. The key lives in session storage (cleared when the browser closes).
chrome.storage.local.get('backendUrl').then(v => { backendInput.value = v.backendUrl || DEFAULT_BACKEND }).catch(() => { backendInput.value = DEFAULT_BACKEND })
chrome.storage.session.get('extensionKey').then(v => { if (v.extensionKey) keyInput.value = v.extensionKey }).catch(() => {})

/** HTTPS anywhere, or plain HTTP only for this machine. Returns the origin, or throws. */
function backendOrigin(raw) {
  let url
  try { url = new URL((raw || DEFAULT_BACKEND).trim()) } catch { throw new Error('Enter a valid backend URL.') }
  const local = url.hostname === '127.0.0.1' || url.hostname === 'localhost'
  if (url.protocol !== 'https:' && !(url.protocol === 'http:' && local)) throw new Error('Backend must use HTTPS (HTTP is allowed only for 127.0.0.1/localhost).')
  if (url.username || url.password) throw new Error('Backend URL must not contain credentials.')
  return url.origin
}

async function currentTab() {
  const [tab] = await chrome.tabs.query({ active: true, currentWindow: true })
  if (!tab?.id || !tab.url) return
  const url = new URL(tab.url)
  if (url.protocol !== 'https:' || !allowedPage(url)) {
    site.textContent = 'Open an application form on ' + globalThis.__lakshyaSites.NAMES + '.'
    return
  }
  targetTab = tab
  site.textContent = 'Supported: ' + url.hostname
  fillButton.disabled = false
}
void currentTab().catch(() => { site.textContent = 'Unable to inspect the current tab.' })

fillButton.addEventListener('click', async () => {
  if (!targetTab?.id) return
  fillButton.disabled = true
  try {
    const origin = backendOrigin(backendInput.value)
    const extensionKey = keyInput.value.trim()
    if (!extensionKey) throw new Error('Enter your extension key before filling.')
    // Must be the first await: Chrome only shows the permission prompt during the click gesture.
    const granted = await chrome.permissions.request({ origins: [origin + '/*'] })
    if (!granted) throw new Error('Permission to reach ' + origin + ' was not granted.')
    await chrome.storage.local.set({ backendUrl: origin })
    await chrome.storage.session.set({ extensionKey })
    result.textContent = 'Reading your Lakshya profile...'
    const latest = await chrome.tabs.get(targetTab.id)
    const url = new URL(latest.url)
    if (url.protocol !== 'https:' || !allowedPage(url)) throw new Error('The tab changed to an unsupported site.')
    let profileResponse
    try {
      profileResponse = await fetch(origin + '/api/extension/profile', {
        cache: 'no-store', credentials: 'omit', headers: { 'X-Lakshya-Extension-Key': extensionKey },
      })
    } catch { throw new Error('Lakshya backend at ' + origin + ' is not reachable. A sleeping free Render service can take a minute to wake; try again.') }
    if (!profileResponse.ok) {
      if (profileResponse.status === 401) throw new Error('Invalid extension key.')
      if (profileResponse.status === 503) throw new Error('LAKSHYA_EXTENSION_KEY is not configured on the backend.')
      throw new Error('Backend returned HTTP ' + profileResponse.status + '.')
    }
    const profile = await profileResponse.json()
    const safeProfile = {
      name: String(profile.name || '').slice(0, 120),
      email: String(profile.email || '').slice(0, 160),
      phone: String(profile.phone || '').slice(0, 40),
      location: String(profile.location || '').slice(0, 200),
    }
    if (!safeProfile.name && !safeProfile.email && !safeProfile.phone) throw new Error('Add your real details to the Lakshya profile first.')
    const results = await chrome.scripting.executeScript({
      target: { tabId: targetTab.id },
      func: function fillOnlyKnownFields(data) {
        // No access to extension state, no click on form submit.
        const parts = data.name.trim().split(/\s+/)
        const firstName = parts[0] || ''
        const lastName = parts.slice(1).join(' ')
        const values = {
          first_name: firstName, firstname: firstName, given_name: firstName,
          last_name: lastName, lastname: lastName, family_name: lastName,
          full_name: data.name, fullname: data.name, candidate_name: data.name,
          name: data.name,
          email: data.email, email_address: data.email,
          phone: data.phone, phone_number: data.phone, mobile: data.phone,
          location: data.location,
        }
        let count = 0
        const skipped = []
        document.querySelectorAll('input').forEach(input => {
          if (!(input instanceof HTMLInputElement)) return
          if (input.disabled || input.readOnly || input.value.trim()) return
          if (!['text','email','tel'].includes(input.type)) return
          if (input.closest('[hidden],[aria-hidden="true"]')) return
          const style = getComputedStyle(input)
          if (style.display === 'none' || style.visibility === 'hidden') return
          let key = (input.getAttribute('name') || input.id || '').toLowerCase()
            .replace(/\[[^\]]*\]/g, '_').replace(/[^a-z0-9]+/g, '_').replace(/^_|_$/g, '')
          // Strip common provider prefixes but keep only exact known field names.
          // (Ashby "_systemfield_name", Recruitee "candidate.name", Greenhouse "job_application[first_name]")
          key = key.replace(/^(job_application_|candidate_|applicant_|systemfield_)/,'')
          const value = values[key]
          if (!value) { skipped.push(key); return }
          // Native setter ensures controlled React forms receive input events.
          const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value')?.set
          if (setter) setter.call(input, value)
          else input.value = value
          input.dispatchEvent(new Event('input', { bubbles: true }))
          input.dispatchEvent(new Event('change', { bubbles: true }))
          count += 1
        })
        return { count, skipped: skipped.length }
      },
      args: [safeProfile],
    })
    const count = results[0]?.result?.count ?? 0
    result.textContent = count
      ? count + ' fields filled. Review every field and submit manually.'
      : 'No supported empty fields found. You can still fill this form manually.'
  } catch (error) { result.textContent = error?.message || 'Could not fill form.' }
  finally { fillButton.disabled = false }
})
