import { useCallback, useEffect, useState } from 'react'
import { Check, Copy, Hash, KeyRound, Laptop, Plus, RefreshCw, ShieldOff, Smartphone, X } from 'lucide-react'
import { api } from '../services/api'
import { timeAgo } from './time'
import './autopilot.css'

type Device = { id: number; name: string; kind: 'ANDROID' | 'EXTENSION' | 'OTHER'; tokenHint: string; createdAt: string; lastUsedAt: string | null; revokedAt: string | null }
type Created = { device: Device; token: string }
const KINDS: { value: Device['kind']; label: string }[] = [
  { value: 'ANDROID', label: 'Phone app' }, { value: 'EXTENSION', label: 'Browser extension' }, { value: 'OTHER', label: 'Other' },
]
const ICONS = { ANDROID: Smartphone, EXTENSION: Laptop, OTHER: KeyRound }
const errorText = (e: unknown) => e instanceof Error ? e.message : 'Something went wrong'
type PairingStarted = { code: string; expiresAt: string }
type PairingStatus = { state: 'NONE' | 'WAITING' | 'PAIRED' | 'EXPIRED' | 'LOCKED'; expiresAt: string | null; deviceName: string | null; triesLeft: number }
const PAIR_SECONDS = 300

/**
 * The code the phone types instead of a long key: shown as two groups of three digits, with a countdown. Waits (checking
 * every 2 seconds) until the phone uses it, then celebrates. Codes last 5 minutes, work once, and lock after 5 wrong tries.
 */
function PairingCard({ started, onNew, onClose, onPaired }: { started: PairingStarted; onNew: () => void; onClose: () => void; onPaired: () => void }) {
  const [status, setStatus] = useState<PairingStatus['state']>('WAITING')
  const [deviceName, setDeviceName] = useState<string | null>(null)
  const [now, setNow] = useState(() => Date.now())
  const [copied, setCopied] = useState(false)
  useEffect(() => {
    let done = false
    const poll = async () => {
      try {
        const s = await api<PairingStatus>('/devices/pairing')
        if (done) return
        setStatus(s.state); setDeviceName(s.deviceName)
        if (s.state === 'PAIRED') { done = true; onPaired() }
      } catch { /* keep showing the code; the next check may work */ }
    }
    const timer = window.setInterval(() => { if (!done) void poll() }, 2000)
    const ticker = window.setInterval(() => setNow(Date.now()), 250)
    return () => { done = true; window.clearInterval(timer); window.clearInterval(ticker) }
  }, [started.code, onPaired])
  const left = Math.max(0, Math.round((new Date(started.expiresAt).getTime() - now) / 1000))
  const shown = status === 'WAITING' && left === 0 ? 'EXPIRED' : status
  const groups = [started.code.slice(0, 3), started.code.slice(3)]
  const copy = async () => { try { await navigator.clipboard.writeText(started.code); setCopied(true); window.setTimeout(() => setCopied(false), 1500) } catch { /* ignore */ } }

  if (shown === 'PAIRED') return <div className="jp-pair jp-pair-done" role="status">
    <span className="jp-pair-check" aria-hidden="true"><Check size={30} strokeWidth={3} /></span>
    <div><strong>Paired with {deviceName ? `"${deviceName}"` : 'your phone'}</strong><span>Your phone is connected. You can revoke it below at any time.</span></div>
    <button type="button" className="jp-outline-action" onClick={onClose}>Done</button>
  </div>
  return <div className={'jp-pair' + (shown !== 'WAITING' ? ' jp-pair-stale' : '')} role="status" aria-live="polite">
    <button type="button" className="jp-pair-close" onClick={onClose} aria-label="Cancel pairing"><X size={16} /></button>
    <div className="jp-pair-label">PAIRING CODE</div>
    <div className="jp-pair-code" aria-label={'Pairing code ' + started.code.split('').join(' ')}>
      {groups.map((g, i) => <span key={i} className="jp-pair-group">{g.split('').map((d, k) => <span key={k} className="jp-pair-digit" style={{ animationDelay: (i * 3 + k) * 60 + 'ms' }}>{d}</span>)}</span>)}
      <button type="button" className="jp-pair-copy" onClick={() => void copy()} aria-label="Copy code">{copied ? <Check size={15} /> : <Copy size={15} />}</button>
    </div>
    {shown === 'WAITING' ? <>
      <div className="jp-pair-timer"><span style={{ width: (left / PAIR_SECONDS) * 100 + '%' }} /></div>
      <p className="jp-pair-help"><strong>Open the Lakshya app</strong>, tap <strong>Pair with a code</strong>, and enter this code. <span className="jp-pair-left">{Math.floor(left / 60)}:{String(left % 60).padStart(2, '0')} left</span></p>
      <p className="jp-pair-waiting"><span className="jp-pair-dot" aria-hidden="true" /> Waiting for your phone…</p>
    </> : <>
      <p className="jp-pair-help">{shown === 'LOCKED' ? 'Too many wrong codes were tried, so this one is locked.' : 'This code has expired.'} Make a new one to pair your phone.</p>
      <button type="button" className="jp-cta" onClick={onNew}><RefreshCw size={15} /> New code</button>
    </>}
  </div>
}

/** Settings panel: pair the phone app / extension with a revocable device key (shown once). */
export default function DevicesPanel() {
  const [devices, setDevices] = useState<Device[]>([])
  const [name, setName] = useState('')
  const [kind, setKind] = useState<Device['kind']>('ANDROID')
  const [fresh, setFresh] = useState<Created | null>(null)
  const [copied, setCopied] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [pairing, setPairing] = useState<PairingStarted | null>(null)

  const load = useCallback(async () => {
    try { setDevices(await api<Device[]>('/devices')) } catch (e) { setError(errorText(e)) }
  }, [])
  useEffect(() => { const t = window.setTimeout(() => void load(), 0); return () => window.clearTimeout(t) }, [load])

  const create = async () => {
    if (!name.trim()) { setError('Give the device a name, e.g. "My phone".'); return }
    setBusy(true); setError(''); setCopied(false)
    try {
      const created = await api<Created>('/devices', { method: 'POST', body: JSON.stringify({ name: name.trim(), kind }) })
      setFresh(created); setName(''); await load()
    } catch (e) { setError(errorText(e)) } finally { setBusy(false) }
  }
  const startPairing = async () => {
    const deviceName = name.trim() || 'My phone'
    setBusy(true); setError(''); setFresh(null)
    try { setPairing(await api<PairingStarted>('/devices/pairing', { method: 'POST', body: JSON.stringify({ name: deviceName, kind: 'ANDROID' }) })) }
    catch (e) { setError(errorText(e)) } finally { setBusy(false) }
  }
  const closePairing = useCallback(() => { setPairing(null); void api<void>('/devices/pairing', { method: 'DELETE' }).catch(() => {}); void load() }, [load])
  const paired = useCallback(() => { setName(''); void load() }, [load])
  const revoke = async (device: Device) => {
    if (!window.confirm(`Revoke "${device.name}"? It will stop working immediately.`)) return
    setBusy(true); setError('')
    try { await api<void>('/devices/' + device.id, { method: 'DELETE' }); if (fresh?.device.id === device.id) setFresh(null); await load() }
    catch (e) { setError(errorText(e)) } finally { setBusy(false) }
  }
  const copy = async () => {
    if (!fresh) return
    try { await navigator.clipboard.writeText(fresh.token); setCopied(true) } catch { setError('Copy failed; select the key and copy it manually.') }
  }
  const active = devices.filter(d => !d.revokedAt)

  return <section className="jp-panel jp-devices">
    <div className="jp-panel-heading">
      <div><div className="jp-eyebrow">CONNECTED DEVICES</div><h3>Your phone and extension.</h3></div>
      <span className="jp-soft-tag">{active.length} ACTIVE</span>
    </div>
    <p>Pair the Lakshya phone app with a 6-digit code, or the browser extension with a device key. Each device can be revoked at any time and can never create other keys.</p>

    <div className="jp-devices-form">
      <label className="jp-field"><span>Device name</span><input value={name} maxLength={60} onChange={e => setName(e.target.value)} placeholder="My phone" /></label>
      <label className="jp-field"><span>Type</span><select value={kind} onChange={e => setKind(e.target.value as Device['kind'])}>{KINDS.map(k => <option key={k.value} value={k.value}>{k.label}</option>)}</select></label>
      {kind === 'ANDROID'
        ? <div className="jp-devices-buttons">
          <button type="button" className="jp-cta" disabled={busy} onClick={() => void startPairing()}><Hash size={16} /> Pair with a code</button>
          <button type="button" className="jp-outline-action" disabled={busy} onClick={() => void create()}><Plus size={15} /> Create key</button>
        </div>
        : <button type="button" className="jp-cta" disabled={busy} onClick={() => void create()}><Plus size={16} /> Create key</button>}
    </div>

    {pairing && <PairingCard key={pairing.code + pairing.expiresAt} started={pairing} onNew={() => void startPairing()} onClose={closePairing} onPaired={paired} />}

    {fresh && <div className="jp-devices-key" role="status">
      <div><strong>Key for "{fresh.device.name}"</strong><span>Shown only once. Paste it into the app or extension now; Lakshya keeps only a fingerprint of it.</span></div>
      <code>{fresh.token}</code>
      <div className="jp-devices-key-actions">
        <button type="button" className="jp-cta" onClick={() => void copy()}>{copied ? <><Check size={15} /> Copied</> : <><Copy size={15} /> Copy key</>}</button>
        <button type="button" className="jp-outline-action" onClick={() => { setFresh(null); void load() }}>Done</button>
      </div>
    </div>}

    {error && <p className="jp-ai-offline" role="alert">{error}</p>}

    <ul className="jp-devices-list">
      {devices.length === 0 && <li className="jp-devices-none">No devices paired yet.</li>}
      {devices.map(d => {
        const Icon = ICONS[d.kind] || KeyRound
        return <li key={d.id} className={d.revokedAt ? 'revoked' : ''}>
          <span className="jp-devices-icon"><Icon size={18} /></span>
          <div><strong>{d.name}</strong><small>{d.tokenHint} · added {timeAgo(d.createdAt)} · {d.revokedAt ? 'revoked ' + timeAgo(d.revokedAt) : d.lastUsedAt ? 'last used ' + timeAgo(d.lastUsedAt) : 'never used'}</small></div>
          {d.revokedAt ? <span className="jp-status">Revoked</span>
            : <button type="button" className="jp-outline-action" disabled={busy} onClick={() => void revoke(d)}><ShieldOff size={15} /> Revoke</button>}
        </li>
      })}
    </ul>
  </section>
}
