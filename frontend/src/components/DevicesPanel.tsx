import { useCallback, useEffect, useState } from 'react'
import { createPortal } from 'react-dom'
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

/** Rolls a digit into place like a slot machine: a column of numbers slides up and stops on the right one. */
function RollDigit({ digit, delay }: { digit: string; delay: number }) {
  const d = Number(digit)
  return <span className="jp-pm-roll" aria-hidden="true">
    <span className="jp-pm-reel" style={{ ['--to' as string]: String(20 + d), animationDelay: delay + 'ms' }}>
      {Array.from({ length: 30 }, (_, i) => <span key={i}>{i % 10}</span>)}
    </span>
  </span>
}

/**
 * Premium pairing panel. A full-screen focus view with the code in six glass tiles (digits roll into place), a laptop
 * and phone joined by a live connection line, a countdown ring and three steps. It checks every 2 seconds whether the
 * phone has used the code; then the tiles flip lime one by one and collapse into a check. Codes last 5 minutes, work
 * once, and lock after 5 wrong tries.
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
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') onClose() }
    window.addEventListener('keydown', onKey)
    return () => { done = true; window.clearInterval(timer); window.clearInterval(ticker); window.removeEventListener('keydown', onKey) }
  }, [started.code, onPaired, onClose])
  const left = Math.max(0, Math.round((new Date(started.expiresAt).getTime() - now) / 1000))
  const shown = status === 'WAITING' && left === 0 ? 'EXPIRED' : status
  const paired = shown === 'PAIRED', stale = shown === 'EXPIRED' || shown === 'LOCKED'
  const digits = started.code.split('')
  const ring = 2 * Math.PI * 22, frac = left / PAIR_SECONDS
  const urgency = left <= 20 ? 'red' : left <= 60 ? 'amber' : ''
  const copy = async () => { try { await navigator.clipboard.writeText(started.code); setCopied(true); window.setTimeout(() => setCopied(false), 1600) } catch { /* ignore */ } }
  const steps = ['Open Lakshya on your phone', 'Tap Pair with a code', 'Type these 6 digits']

  // A portal to <body>: the Settings page sits in a transformed container, which would trap position:fixed.
  return createPortal(<div className="jp-pm-backdrop" onMouseDown={onClose}>
    <section className={'jp-pm' + (paired ? ' paired' : '') + (stale ? ' stale' : '')} role="dialog" aria-modal="true" aria-label="Pair your phone" onMouseDown={e => e.stopPropagation()}>
      <span className="jp-pm-glow" aria-hidden="true" />
      <button type="button" className="jp-pm-close" onClick={onClose} aria-label="Close"><X size={18} /></button>

      <div className="jp-pm-link" aria-hidden="true">
        <span className="jp-pm-node"><Laptop size={22} /></span>
        <svg className="jp-pm-line" viewBox="0 0 200 8" preserveAspectRatio="none"><line x1="0" y1="4" x2="200" y2="4" /></svg>
        <span className="jp-pm-node phone"><Smartphone size={22} /></span>
      </div>

      <div className="jp-pm-eyebrow">{paired ? 'CONNECTED' : 'PAIR YOUR PHONE'}</div>
      <h3 className="jp-pm-title">{paired ? <>Paired with {deviceName ? <span>“{deviceName}”</span> : 'your phone'}</> : stale ? (shown === 'LOCKED' ? 'This code is locked' : 'This code has expired') : 'Enter this code in the Lakshya app'}</h3>

      <div className="jp-pm-stage">
        <div className="jp-pm-code" aria-label={paired ? 'Paired' : 'Pairing code ' + digits.join(' ')} role="img">
          {digits.map((d, i) => <span key={i} className="jp-pm-slot" style={{ ['--i' as string]: String(i) }}>
            {i === 3 && <span className="jp-pm-sep" aria-hidden="true" />}
            <span className="jp-pm-tile"><RollDigit digit={d} delay={140 + i * 90} /></span>
          </span>)}
        </div>
        <span className="jp-pm-done" aria-hidden="true">
          <svg viewBox="0 0 52 52"><circle cx="26" cy="26" r="24" /><path d="M15 27 l7.5 7.5 L37 19" /></svg>
          {Array.from({ length: 12 }, (_, i) => <i key={i} style={{ ['--a' as string]: i * 30 + 'deg' }} />)}
        </span>
      </div>

      {!paired && !stale && <>
        <div className="jp-pm-meta">
          <span className={'jp-pm-timer ' + urgency} aria-label={`${Math.floor(left / 60)} minutes ${left % 60} seconds left`}>
            <svg viewBox="0 0 52 52"><circle className="track" cx="26" cy="26" r="22" /><circle className="bar" cx="26" cy="26" r="22" style={{ strokeDasharray: ring, strokeDashoffset: ring * (1 - frac) }} /></svg>
            <b>{Math.floor(left / 60)}:{String(left % 60).padStart(2, '0')}</b>
          </span>
          <button type="button" className="jp-pm-copy" onClick={() => void copy()}>{copied ? <><Check size={15} /> Copied</> : <><Copy size={15} /> Copy code</>}</button>
        </div>
        <ol className="jp-pm-steps">
          {steps.map((t, i) => <li key={i} className={i === 2 ? 'now' : ''}><span>{i + 1}</span>{t}</li>)}
        </ol>
        <p className="jp-pm-wait" role="status"><span className="jp-pm-dot" aria-hidden="true" />Waiting for your phone… <small>Works once · locks after 5 wrong tries</small></p>
      </>}

      {stale && <div className="jp-pm-actions">
        <p className="jp-pm-note">{shown === 'LOCKED' ? 'Too many wrong codes were tried.' : 'Codes last 5 minutes.'} Make a new one to pair your phone.</p>
        <button type="button" className="jp-cta" onClick={onNew}><RefreshCw size={15} /> New code</button>
      </div>}

      {paired && <div className="jp-pm-actions">
        <p className="jp-pm-note">Approvals, alerts and auto-apply now reach your phone. You can revoke it any time in Connected devices.</p>
        <button type="button" className="jp-cta" onClick={onClose}>Done</button>
      </div>}
    </section>
  </div>, document.body)
}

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
