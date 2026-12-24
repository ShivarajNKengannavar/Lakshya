/* Popup section: pair this computer for auto-apply with a Lakshya device key. */
const apKey = document.getElementById('device-key')
const apEnabled = document.getElementById('autoapply-enabled')
const apSave = document.getElementById('autoapply-save')
const apRun = document.getElementById('autoapply-run')
const apStatus = document.getElementById('autoapply-status')

function showStatus(text) { apStatus.textContent = text }
chrome.storage.local.get(['deviceKey', 'autoApplyEnabled', 'lastRun']).then(v => {
  if (v.deviceKey) apKey.value = v.deviceKey
  apEnabled.checked = !!v.autoApplyEnabled
  if (v.lastRun) showStatus(new Date(v.lastRun.at).toLocaleTimeString() + ': ' + v.lastRun.text)
}).catch(() => {})

apSave.addEventListener('click', async () => {
  try {
    const origin = backendOrigin(backendInput.value)          // defined in popup.js
    const key = apKey.value.trim()
    if (apEnabled.checked && !/^(lkd|jpd)_[A-Za-z0-9_-]{43}$/.test(key)) throw new Error('Paste the device key from Lakshya Settings, Connected devices.')
    const granted = await chrome.permissions.request({ origins: [origin + '/*'] })
    if (!granted) throw new Error('Permission to reach ' + origin + ' was not granted.')
    await chrome.storage.local.set({ backendUrl: origin, deviceKey: key, autoApplyEnabled: apEnabled.checked })
    if (apEnabled.checked) await chrome.alarms.create('lakshya-autoapply', { periodInMinutes: 2 })
    else await chrome.alarms.clear('lakshya-autoapply')
    showStatus(apEnabled.checked ? 'Auto-apply is on for this computer. Checks every 2 minutes while Chrome is open.' : 'Auto-apply is off for this computer.')
  } catch (e) { showStatus(e.message || 'Could not save.') }
})
apRun.addEventListener('click', async () => {
  showStatus('Checking for approved jobs…')
  await chrome.runtime.sendMessage({ type: 'lakshya-run-now' })
  const v = await chrome.storage.local.get('lastRun')
  showStatus(v.lastRun ? v.lastRun.text : 'Done.')
})
