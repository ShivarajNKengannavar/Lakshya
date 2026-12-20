import { useCallback, useEffect, useState } from 'react'
import { Check, MessageSquareText, Pencil, Plus, ShieldAlert, Trash2, X } from 'lucide-react'
import { api } from '../services/api'
import { timeAgo } from './time'
import './autopilot.css'

type Details = {
  linkedinUrl: string; githubUrl: string; portfolioUrl: string; workAuthorization: string
  noticePeriod: string; expectedSalary: string; relocation: string; yearsExperience: string
}
type Answer = { id: number; question: string; answer: string; keywords: string; updatedAt: string }
type Draft = { id: number | null; question: string; answer: string; keywords: string }

const EMPTY_DETAILS: Details = { linkedinUrl: '', githubUrl: '', portfolioUrl: '', workAuthorization: '', noticePeriod: '', expectedSalary: '', relocation: '', yearsExperience: '' }
const DETAIL_FIELDS: { key: keyof Details; label: string; placeholder: string; max: number }[] = [
  { key: 'linkedinUrl', label: 'LinkedIn', placeholder: 'https://www.linkedin.com/in/you', max: 200 },
  { key: 'githubUrl', label: 'GitHub', placeholder: 'https://github.com/you', max: 200 },
  { key: 'portfolioUrl', label: 'Portfolio', placeholder: 'https://your-site.dev', max: 200 },
  { key: 'workAuthorization', label: 'Work authorisation', placeholder: 'Indian citizen; no sponsorship needed', max: 200 },
  { key: 'noticePeriod', label: 'Notice period / start date', placeholder: 'Immediate', max: 100 },
  { key: 'expectedSalary', label: 'Expected salary', placeholder: '6-8 LPA', max: 100 },
  { key: 'relocation', label: 'Relocation', placeholder: 'Open to Bengaluru, Pune or remote', max: 200 },
  { key: 'yearsExperience', label: 'Years of experience', placeholder: '0 (fresher)', max: 50 },
]
const COMMON: { question: string; keywords: string }[] = [
  { question: 'Tell us about yourself', keywords: 'about yourself, introduce, background' },
  { question: 'Why are you interested in this role?', keywords: 'why, interested, motivation, this role' },
  { question: 'Are you open to remote or hybrid work?', keywords: 'remote, hybrid, on-site, office' },
  { question: 'When can you start?', keywords: 'start, availability, joining, notice' },
  { question: 'How did you hear about us?', keywords: 'hear about, source, referral, find this job' },
  { question: 'Describe a project you are proud of', keywords: 'project, proud, built, example' },
]
const errorText = (e: unknown) => e instanceof Error ? e.message : 'Something went wrong'

/** Profile: details and saved answers that auto-apply fills into application forms. */
export default function AnswerBank() {
  const [details, setDetails] = useState<Details>(EMPTY_DETAILS)
  const [answers, setAnswers] = useState<Answer[]>([])
  const [draft, setDraft] = useState<Draft | null>(null)
  const [busy, setBusy] = useState<string | null>(null)
  const [message, setMessage] = useState<{ ok: boolean; text: string } | null>(null)

  const load = useCallback(async () => {
    try {
      const [d, a] = await Promise.all([api<Details>('/profile/application-details'), api<Answer[]>('/answers')])
      setDetails({ ...EMPTY_DETAILS, ...Object.fromEntries(Object.entries(d).map(([k, v]) => [k, v ?? ''])) }); setAnswers(a)
    } catch (e) { setMessage({ ok: false, text: errorText(e) }) }
  }, [])
  useEffect(() => { const t = window.setTimeout(() => void load(), 0); return () => window.clearTimeout(t) }, [load])

  const act = async (key: string, work: () => Promise<unknown>, ok: string) => {
    setBusy(key); setMessage(null)
    try { await work(); setMessage({ ok: true, text: ok }); await load(); return true }
    catch (e) { setMessage({ ok: false, text: errorText(e) }); return false }
    finally { setBusy(null) }
  }
  const saveDetails = () => void act('details', () => api('/profile/application-details', { method: 'PUT', body: JSON.stringify(details) }), 'Application details saved.')
  const saveDraft = async () => {
    if (!draft) return
    const body = JSON.stringify({ question: draft.question, answer: draft.answer, keywords: draft.keywords })
    const done = await act('answer', () => draft.id
      ? api('/answers/' + draft.id, { method: 'PUT', body })
      : api('/answers', { method: 'POST', body }), draft.id ? 'Answer updated.' : 'Answer saved.')
    if (done) setDraft(null)
  }
  const remove = (a: Answer) => {
    if (!window.confirm(`Delete the saved answer to "${a.question}"?`)) return
    void act('delete-' + a.id, () => api('/answers/' + a.id, { method: 'DELETE' }), 'Answer deleted.')
  }
  const unused = COMMON.filter(c => !answers.some(a => a.question.toLowerCase() === c.question.toLowerCase()))
  const filled = DETAIL_FIELDS.filter(f => details[f.key].trim()).length

  return <section className="jp-panel jp-answers">
    <div className="jp-panel-heading">
      <div><div className="jp-eyebrow">ANSWER BANK</div><h3>Answers, ready before you are.</h3></div>
      <span className="jp-soft-tag">{filled}/{DETAIL_FIELDS.length} DETAILS · {answers.length} ANSWERS</span>
    </div>
    <p>Auto-apply fills application forms only from what you save here, and shows you the exact answers before anything is sent.</p>

    <div className="jp-answers-details">
      {DETAIL_FIELDS.map(f => <label key={f.key} className="jp-field"><span>{f.label}</span>
        <input value={details[f.key]} maxLength={f.max} placeholder={f.placeholder} onChange={e => setDetails(d => ({ ...d, [f.key]: e.target.value }))} /></label>)}
    </div>
    <button type="button" className="jp-cta" disabled={busy !== null} onClick={saveDetails}>{busy === 'details' ? 'Saving…' : 'Save details'} <Check size={16} /></button>

    <div className="jp-answers-note"><ShieldAlert size={16} /><span>Gender, ethnicity, disability and veteran questions are never answered for you. They always come back to you.</span></div>

    <div className="jp-answers-head">
      <h4><MessageSquareText size={17} /> Saved answers</h4>
      {!draft && <button type="button" className="jp-outline-action" onClick={() => setDraft({ id: null, question: '', answer: '', keywords: '' })}><Plus size={15} /> New answer</button>}
    </div>
    {!draft && unused.length > 0 && <div className="jp-answers-suggest">
      <span>Quick add:</span>
      {unused.map(c => <button type="button" key={c.question} onClick={() => setDraft({ id: null, question: c.question, answer: '', keywords: c.keywords })}><Plus size={12} />{c.question}</button>)}
    </div>}

    {draft && <div className="jp-answers-editor">
      <label className="jp-field"><span>Question</span><input value={draft.question} maxLength={300} onChange={e => setDraft({ ...draft, question: e.target.value })} placeholder="Tell us about yourself" /></label>
      <label className="jp-field"><span>Your answer</span><textarea rows={5} maxLength={3000} value={draft.answer} onChange={e => setDraft({ ...draft, answer: e.target.value })} placeholder="Write it the way you'd want a recruiter to read it." /><small>{draft.answer.length}/3000</small></label>
      <label className="jp-field"><span>Keywords that identify this question</span><input value={draft.keywords} maxLength={300} onChange={e => setDraft({ ...draft, keywords: e.target.value })} placeholder="about yourself, introduce" /><small>Comma separated. Used to match form questions to this answer.</small></label>
      <div className="jp-answers-editor-actions">
        <button type="button" className="jp-cta" disabled={busy !== null || draft.question.trim().length < 3 || !draft.answer.trim()} onClick={() => void saveDraft()}>{busy === 'answer' ? 'Saving…' : 'Save answer'} <Check size={16} /></button>
        <button type="button" className="jp-outline-action" onClick={() => setDraft(null)}><X size={15} /> Cancel</button>
      </div>
    </div>}

    {message && <p className={message.ok ? 'jp-answers-ok' : 'jp-ai-offline'} role={message.ok ? 'status' : 'alert'}>{message.text}</p>}

    <ul className="jp-answers-list">
      {answers.length === 0 && !draft && <li className="jp-devices-none">No saved answers yet. Start with a quick-add question above.</li>}
      {answers.map(a => <li key={a.id}>
        <div><strong>{a.question}</strong><p>{a.answer}</p><small>{a.keywords ? 'Matches: ' + a.keywords + ' · ' : ''}updated {timeAgo(a.updatedAt)}</small></div>
        <div className="jp-answers-row-actions">
          <button type="button" className="jp-icon" title="Edit" aria-label={'Edit answer to ' + a.question} onClick={() => setDraft({ id: a.id, question: a.question, answer: a.answer, keywords: a.keywords || '' })}><Pencil size={15} /></button>
          <button type="button" className="jp-icon" title="Delete" aria-label={'Delete answer to ' + a.question} disabled={busy !== null} onClick={() => remove(a)}><Trash2 size={15} /></button>
        </div>
      </li>)}
    </ul>
  </section>
}
