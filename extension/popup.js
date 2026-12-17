/* JobPilot Assisted Apply. Runs on user click only. No submission code. */
const site = document.getElementById('site')
const fillButton = document.getElementById('fill')
const result = document.getElementById('result')
const accessKeyInput = document.getElementById('access-key')
const allowed = hostname =>
  hostname === 'boards.greenhouse.io' ||
  hostname === 'job-boards.greenhouse.io' ||
  hostname === 'jobs.lever.co'
let targetTab = null

async function currentTab() {
  const [tab] = await chrome.tabs.query({ active: true, currentWindow: true })
  if (!tab?.id || !tab.url) return
  const url = new URL(tab.url)
  if (url.protocol !== 'https:' || !allowed(url.hostname)) {
    site.textContent = 'Open an official Greenhouse or Lever application.'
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
  result.textContent = 'Reading your local profile...'
  try {
    const latest = await chrome.tabs.get(targetTab.id)
    const url = new URL(latest.url)
    if (url.protocol !== 'https:' || !allowed(url.hostname)) throw new Error('The tab changed to an unsupported site.')
    const accessKey = accessKeyInput.value.trim()
    if (!accessKey) throw new Error('Enter your private access key before filling.')
    const profileResponse = await fetch('http://127.0.0.1:8080/api/profile', {
      cache: 'no-store', headers: { 'Authorization': 'Bearer ' + accessKey },
    })
    if (!profileResponse.ok) throw new Error(profileResponse.status === 401 ? 'Invalid access key.' : 'Local JobPilot backend is not reachable.')
    const profile = await profileResponse.json()
    const safeProfile = {
      name: String(profile.name || '').slice(0, 120),
      email: String(profile.email || '').slice(0, 160),
      phone: String(profile.phone || '').slice(0, 40),
      location: String(profile.location || '').slice(0, 200),
    }
    if (!safeProfile.name && !safeProfile.email && !safeProfile.phone) throw new Error('Add your real details to the JobPilot profile first.')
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
          key = key.replace(/^(job_application_|candidate_|applicant_)/,'')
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
