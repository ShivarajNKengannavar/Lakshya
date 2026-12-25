import { useCallback, useEffect, useRef, useState } from 'react'
import { RefreshCw, Trash2, Upload, Users } from 'lucide-react'
import { api } from '../services/api'
import type { ContactImport, ContactSummary } from '../services/api'

/**
 * Settings panel for the owner's own recruiter list: import a CSV, check the companies for public job boards,
 * and delete everything. The list stays in the owner's database; Lakshya never writes to these people.
 */
export default function RecruiterContacts() {
  const [summary, setSummary] = useState<ContactSummary | null>(null)
  const [busy, setBusy] = useState(false)
  const [note, setNote] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const fileRef = useRef<HTMLInputElement>(null)

  const load = useCallback(async () => {
    try { setSummary(await api<ContactSummary>('/contacts/summary')) } catch (e) { setError(e instanceof Error ? e.message : 'Could not load contacts') }
  }, [])
  useEffect(() => { const t = window.setTimeout(() => void load(), 0); return () => window.clearTimeout(t) }, [load])
  // While companies are being checked, refresh the progress every few seconds.
  useEffect(() => {
    if (!summary?.checking) return
    const t = setInterval(() => { void load() }, 3000)
    return () => clearInterval(t)
  }, [summary?.checking, load])

  async function upload(file: File) {
    setBusy(true); setError(null); setNote(null)
    try {
      const body = new FormData(); body.append('file', file)
      const r = await api<ContactImport>('/contacts/import', { method: 'POST', body })
      setNote(`Added ${r.added} contacts at ${r.companies} companies` + (r.duplicates ? `, ${r.duplicates} already here` : '') + (r.skipped ? `, ${r.skipped} skipped (no name, company or way to reach them)` : '') + '.' + (r.newCompanies ? ' Checking the new companies for job boards now.' : ''))
      await load()
    } catch (e) { setError(e instanceof Error ? e.message : 'Import failed') } finally { setBusy(false); if (fileRef.current) fileRef.current.value = '' }
  }
  async function check(recheck: boolean) {
    setError(null); setNote(null)
    try { setSummary(await api<ContactSummary>('/contacts/find-boards?recheck=' + recheck, { method: 'POST' })) } catch (e) { setError(e instanceof Error ? e.message : 'Could not start the check') }
  }
  async function removeAll() {
    if (!window.confirm('Delete all imported recruiter contacts and their companies? Job boards already found stay in your sources.')) return
    setBusy(true); setError(null)
    try { await api<void>('/contacts', { method: 'DELETE' }); setNote('All recruiter contacts were deleted.'); await load() } catch (e) { setError(e instanceof Error ? e.message : 'Delete failed') } finally { setBusy(false) }
  }

  const s = summary
  return (
    <section className="jp-panel jp-contacts-panel">
      <div className="jp-eyebrow">RECRUITER CONTACTS</div>
      <h3>Your list of HR contacts.</h3>
      <p>Import your own list as a CSV (in Google Sheets: File, Download, Comma-separated values). Lakshya keeps the name, title, work email, LinkedIn and city, never phone numbers or personal emails. It checks each company for a job board it can read, and shows the right people on jobs at those companies. Lakshya never messages anyone; you do.</p>
      {s && s.contacts > 0 && (
        <div className="jp-contacts-stats">
          <div><strong>{s.contacts}</strong><span>contacts</span></div>
          <div><strong>{s.companies}</strong><span>companies</span></div>
          <div><strong>{s.boardsFound}</strong><span>job boards found</span></div>
          <div><strong>{s.contacted}</strong><span>contacted</span></div>
        </div>
      )}
      {s?.checking && <p className="jp-contacts-progress" role="status"><RefreshCw size={14} className="jp-spin"/> Checking companies for job boards: {s.progress} of {s.total}…</p>}
      {s && !s.checking && s.contacts > 0 && s.checked < s.companies && <p className="jp-contacts-progress">{s.companies - s.checked} companies not checked yet.</p>}
      {note && <p className="jp-contacts-note" role="status">{note}</p>}
      {error && <p className="jp-contacts-error" role="alert">{error}</p>}
      <div className="jp-contacts-actions">
        <input ref={fileRef} type="file" accept=".csv,text/csv" hidden onChange={e => { const f = e.target.files?.[0]; if (f) void upload(f) }}/>
        <button type="button" className="jp-outline-action" disabled={busy} onClick={() => fileRef.current?.click()}><Upload size={16}/> {busy ? 'Working…' : 'Import CSV'}</button>
        {s && s.contacts > 0 && <>
          <button type="button" className="jp-outline-action" disabled={busy || s.checking} onClick={() => void check(s.checked < s.companies ? false : true)}><Users size={16}/> {s.checked < s.companies ? 'Find job boards' : 'Check all again'}</button>
          <button type="button" className="jp-danger-link" disabled={busy} onClick={() => void removeAll()}><Trash2 size={15}/> Delete all contacts</button>
        </>}
      </div>
    </section>
  )
}
