import { useEffect, useState } from 'react'
import { Check, Copy, ExternalLink, Mail, PenLine } from 'lucide-react'
import { api } from '../services/api'
import type { ContactView, OutreachDraft } from '../services/api'

/**
 * "People at {company}" in the job details: contacts from the owner's own list at this company, with a short
 * message draft the owner can copy, email or paste into LinkedIn. Nothing is sent by Lakshya.
 * Rendered with key={jobId}, so each job starts with fresh state.
 */
export default function JobContacts({ jobId, company }: { jobId: number; company: string }) {
  const [people, setPeople] = useState<ContactView[]>([])
  const [openId, setOpenId] = useState<number | null>(null)
  const [draft, setDraft] = useState<OutreachDraft | null>(null)
  const [text, setText] = useState('')
  const [writing, setWriting] = useState(false)
  const [copied, setCopied] = useState(false)

  useEffect(() => {
    let live = true
    api<ContactView[]>('/contacts/for-job/' + jobId).then(p => { if (live) setPeople(p) }).catch(() => { /* no list imported, or not signed in */ })
    return () => { live = false }
  }, [jobId])

  if (!people.length) return null

  async function write(p: ContactView) {
    setOpenId(p.id); setDraft(null); setText(''); setWriting(true); setCopied(false)
    try {
      const d = await api<OutreachDraft>('/contacts/draft', { method: 'POST', body: JSON.stringify({ contactId: p.id, jobId }) })
      setDraft(d); setText(d.body)
    } catch (e) { setText(e instanceof Error ? 'Could not write a draft: ' + e.message : 'Could not write a draft.') } finally { setWriting(false) }
  }
  async function copy() {
    try { await navigator.clipboard.writeText(text); setCopied(true); setTimeout(() => setCopied(false), 1800) } catch { /* clipboard blocked */ }
  }
  async function toggleContacted(p: ContactView) {
    try {
      const updated = await api<ContactView>(`/contacts/${p.id}/contacted`, { method: 'POST', body: JSON.stringify({ contacted: !p.contactedAt }) })
      setPeople(list => list.map(x => x.id === p.id ? updated : x))
    } catch { /* leave as it was */ }
  }

  return (
    <div className="jp-people">
      <div className="jp-eyebrow">PEOPLE AT {company.toUpperCase()} · FROM YOUR LIST</div>
      <ul>
        {people.map(p => (
          <li key={p.id} className={p.contactedAt ? 'contacted' : ''}>
            <div className="jp-person">
              <div>
                <strong>{p.fullName}</strong>
                <small>{[p.title, p.city].filter(Boolean).join(' · ')}</small>
                {p.contactedAt && <small className="jp-person-done"><Check size={12}/> Contacted {new Date(p.contactedAt).toLocaleDateString()}</small>}
              </div>
              <div className="jp-person-actions">
                {p.linkedinUrl && <a className="jp-outline-action" href={p.linkedinUrl} target="_blank" rel="noopener noreferrer">LinkedIn <ExternalLink size={13}/></a>}
                <button type="button" className="jp-outline-action" onClick={() => void write(p)}><PenLine size={14}/> Write message</button>
              </div>
            </div>
            {openId === p.id && (
              <div className="jp-draft">
                {writing ? <p className="jp-ai-wait" role="status">Writing a short note from your profile…</p> : <>
                  {draft && <small className="jp-draft-meta">{draft.aiGenerated ? 'Written with AI from your profile. Check it before sending.' : 'From a template and your profile. Edit it to make it yours.'}</small>}
                  <textarea value={text} onChange={e => setText(e.target.value)} rows={8} aria-label={'Message to ' + p.fullName}/>
                  <div className="jp-draft-actions">
                    <button type="button" className="jp-cta" onClick={() => void copy()}>{copied ? <><Check size={15}/> Copied</> : <><Copy size={15}/> Copy</>}</button>
                    {p.email && <a className="jp-outline-action" href={`mailto:${p.email}?subject=${encodeURIComponent(draft?.subject || '')}&body=${encodeURIComponent(text)}`}><Mail size={14}/> Email</a>}
                    {p.linkedinUrl && <a className="jp-outline-action" href={p.linkedinUrl} target="_blank" rel="noopener noreferrer" onClick={() => void copy()}>Copy and open LinkedIn <ExternalLink size={13}/></a>}
                    <button type="button" className="jp-outline-action" onClick={() => void toggleContacted(p)}>{p.contactedAt ? 'Not contacted' : <><Check size={14}/> Mark as contacted</>}</button>
                  </div>
                </>}
              </div>
            )}
          </li>
        ))}
      </ul>
    </div>
  )
}
