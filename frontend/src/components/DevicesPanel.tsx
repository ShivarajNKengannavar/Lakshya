import { useCallback, useEffect, useState } from 'react'
import { Check, Copy, KeyRound, Laptop, Plus, ShieldOff, Smartphone } from 'lucide-react'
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

/** Settings panel: pair the phone app / extension with a revocable device key (shown once). */
export default function DevicesPanel() {
  const [devices, setDevices] = useState<Device[]>([])
  const [name, setName] = useState('')
  const [kind, setKind] = useState<Device['kind']>('ANDROID')
  const [fresh, setFresh] = useState<Created | null>(null)
  const [copied, setCopied] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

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
    <p>Pair the JobPilot phone app or the browser extension with a device key. Each key can be revoked at any time and can never create other keys.</p>

    <div className="jp-devices-form">
      <label className="jp-field"><span>Device name</span><input value={name} maxLength={60} onChange={e => setName(e.target.value)} placeholder="My phone" /></label>
      <label className="jp-field"><span>Type</span><select value={kind} onChange={e => setKind(e.target.value as Device['kind'])}>{KINDS.map(k => <option key={k.value} value={k.value}>{k.label}</option>)}</select></label>
      <button type="button" className="jp-cta" disabled={busy} onClick={() => void create()}><Plus size={16} /> Create key</button>
    </div>

    {fresh && <div className="jp-devices-key" role="status">
      <div><strong>Key for "{fresh.device.name}"</strong><span>Shown only once. Paste it into the app or extension now; JobPilot keeps only a fingerprint of it.</span></div>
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
