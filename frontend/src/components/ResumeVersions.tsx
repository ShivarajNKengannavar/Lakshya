import { useCallback, useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { FileText, Pencil, Plus, Trash2, X, Check } from 'lucide-react'
import { api } from '../services/api'
import type { ResumeItem } from '../services/api'
import './autopilot.css'

const MAX = 4

/** Résumé versions: the main résumé plus up to 3 named versions. Lakshya picks the best one for each job. */
export default function ResumeVersions({ onChanged }: { onChanged?: () => void }) {
  const [items, setItems] = useState<ResumeItem[]>([])
  const [label, setLabel] = useState('')
  const [file, setFile] = useState<File | null>(null)
  const [editing, setEditing] = useState<number | null>(null)
  const [editLabel, setEditLabel] = useState('')
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState<{ ok: boolean; text: string } | null>(null)

  const load = useCallback(() => api<ResumeItem[]>('/resumes').then(setItems).catch(() => { /* the workspace shows backend problems */ }), [])
  useEffect(() => { void api<ResumeItem[]>('/resumes').then(setItems).catch(() => {}) }, [])

  const act = async (work: () => Promise<unknown>, ok: string) => {
    setBusy(true); setMessage(null)
    try { await work(); await load(); onChanged?.(); setMessage({ ok: true, text: ok }) }
    catch (e) { setMessage({ ok: false, text: e instanceof Error ? e.message : 'Something went wrong.' }) }
    finally { setBusy(false) }
  }
  const add = (e: FormEvent) => {
    e.preventDefault()
    if (!label.trim() || !file) { setMessage({ ok: false, text: 'Give the résumé a short name and choose its PDF.' }); return }
    const form = new FormData(); form.append('label', label.trim()); form.append('file', file)
    void act(() => api('/resumes', { method: 'POST', body: form }), 'Résumé added. Lakshya will pick it when it fits a job best.')
      .then(() => { setLabel(''); setFile(null) })
  }
  const hasMain = items.some(i => i.main)
  const full = items.length >= MAX

  return <section className="jp-panel jp-resumes" aria-labelledby="jp-resumes-title">
    <div className="jp-eyebrow">RÉSUMÉ VERSIONS</div>
    <h3 id="jp-resumes-title">The right résumé for each job</h3>
    <p>Keep up to {MAX} résumés, such as "Backend Java" and "Full-stack". For every job, Lakshya picks the one whose words best match the job's title and your skills. You can change the pick on the Approvals page. Nothing is sent anywhere to decide.</p>
    <ul className="jp-resumes-list">
      {items.map(item => <li key={item.id}>
        <FileText size={18} aria-hidden="true" />
        {editing === item.id
          ? <form className="jp-resumes-rename" onSubmit={e => { e.preventDefault(); void act(() => api('/resumes/' + item.id, { method: 'PATCH', body: JSON.stringify({ label: editLabel }) }), 'Name saved.').then(() => setEditing(null)) }}>
              <input aria-label="Résumé name" value={editLabel} maxLength={60} onChange={e => setEditLabel(e.target.value)} autoFocus />
              <button type="submit" className="jp-icon" aria-label="Save name" disabled={busy}><Check size={16} /></button>
              <button type="button" className="jp-icon" aria-label="Cancel" onClick={() => setEditing(null)}><X size={16} /></button>
            </form>
          : <div><strong>{item.label}</strong><small>{item.filename}</small></div>}
        {!item.main && editing !== item.id && <>
          <button type="button" className="jp-icon" aria-label={'Rename ' + item.label} disabled={busy} onClick={() => { setEditing(item.id); setEditLabel(item.label) }}><Pencil size={15} /></button>
          <button type="button" className="jp-icon" aria-label={'Remove ' + item.label} disabled={busy}
            onClick={() => { if (confirm('Remove "' + item.label + '"? Jobs set to use it will go back to the best match.')) void act(() => api('/resumes/' + item.id, { method: 'DELETE' }), 'Résumé removed.') }}><Trash2 size={15} /></button>
        </>}
        {item.main && <span className="jp-resumes-tag">Main · change it above</span>}
      </li>)}
      {!hasMain && <li className="jp-resumes-empty">Upload your main résumé above first.</li>}
    </ul>
    {hasMain && !full && <form className="jp-resumes-add" onSubmit={add}>
      <input aria-label="Name for the new résumé" placeholder='Name, e.g. "Backend Java"' value={label} maxLength={60} onChange={e => setLabel(e.target.value)} />
      <label className="jp-outline-action jp-resumes-file">
        <input type="file" accept="application/pdf,.pdf" onChange={e => setFile(e.target.files?.[0] ?? null)} />
        {file ? file.name : 'Choose PDF'}
      </label>
      <button type="submit" className="jp-cta" disabled={busy}><Plus size={16} /> {busy ? 'Adding…' : 'Add résumé'}</button>
    </form>}
    {hasMain && full && <p className="jp-resumes-note">You have {MAX} résumés, the most Lakshya keeps. Remove one to add another.</p>}
    {message && <p className={'jp-resumes-msg ' + (message.ok ? 'ok' : 'err')} role="status">{message.text}</p>}
  </section>
}
