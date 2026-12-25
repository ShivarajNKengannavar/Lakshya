import { AnimatePresence, motion, useReducedMotion } from 'framer-motion'
import { ArrowUpRight, Check, ClipboardCopy, Inbox, RefreshCw, ScanSearch, Sparkles, UserRound, X } from 'lucide-react'
import { useEffect, useState } from 'react'
import { api } from '../services/api'
import type { Approval, AutoApplyMode, Job, ResumeItem } from '../services/api'
import { timeAgo } from './time'
import './autopilot.css'

type Props = {
  items: Approval[]
  busy: string | null
  profileReady: boolean
  onApprove: (item: Approval) => void
  onSkip: (item: Approval) => void
  onApply: (item: Approval) => void
  onScan: (rescan: boolean) => void
  onView: (job: Job) => void
  onProfile: () => void
  mode: AutoApplyMode | null
  onMode: (mode: AutoApplyMode) => void
  onRetry: (item: Approval) => void
  onResume: (item: Approval, resumeId: number | null) => void
}

const MODES: { value: AutoApplyMode; label: string; hint: string }[] = [
  { value: 'OFF', label: 'Off', hint: 'Approved jobs wait for you to apply yourself.' },
  { value: 'PRACTICE', label: 'Practice', hint: 'The extension fills each approved form and stops. You check it and press Submit.' },
  { value: 'AUTO_SUBMIT', label: 'Auto-submit', hint: 'The extension submits when nothing needs you, and saves the confirmation.' },
]
/** Friendly name of the site a job link opens, e.g. "Remotive" or "naukri.com". */
function siteName(url: string | undefined): string {
  try {
    const host = new URL(url || '').hostname.toLowerCase().replace(/^www\./, '')
    const known: [RegExp, string][] = [[/(^|\.)remotive\.com$/, 'Remotive'], [/(^|\.)remoteok\.com$/, 'RemoteOK'],
      [/(^|\.)arbeitnow\.com$/, 'Arbeitnow'], [/(^|\.)adzuna\./, 'Adzuna'], [/(^|\.)jooble\.org$/, 'Jooble'],
      [/(^|\.)himalayas\.app$/, 'Himalayas'], [/(^|\.)linkedin\.com$/, 'LinkedIn'], [/(^|\.)naukri\.com$/, 'Naukri'],
      [/(^|\.)indeed\./, 'Indeed'], [/(^|\.)internshala\.com$/, 'Internshala'], [/(^|\.)wellfound\.com$/, 'Wellfound'],
      [/(^|\.)glassdoor\./, 'Glassdoor']]
    return known.find(([re]) => re.test(host))?.[1] || host
  } catch { return 'the job site' }
}

/** Where an approved application stands, in plain words. */
function applyStatus(item: Approval, mode: AutoApplyMode | null): { tone: string; text: string } {
  if (!item.autoApplySupported) return { tone: 'muted', text: 'Apply yourself on ' + siteName(item.job?.url) + ': Lakshya can\'t fill this site\'s form' }
  switch (item.applyState) {
    case 'FILLING': return { tone: 'busy', text: 'Filling the application now…' }
    case 'REVIEW': return { tone: 'lime', text: item.applyNote || 'Filled. Check the open tab and press Submit' }
    case 'NEEDS_YOU': return { tone: 'warn', text: item.applyNote || 'Needs you' }
    case 'FAILED': return item.applyAttempts >= 3
      ? { tone: 'warn', text: (item.applyNote || 'Auto-apply could not finish') + ' Apply yourself.' }
      : { tone: 'muted', text: 'Will retry (' + item.applyAttempts + '/3): ' + (item.applyNote || '') }
    default: return mode === 'OFF' || !mode ? { tone: 'muted', text: 'Auto-apply is off' } : { tone: 'blue', text: 'Queued for auto-apply (cloud or your computer)' }
  }
}

/** "Role: X · Skills: a, b · Level: entry" -> structured chips. */
function parseReasons(reasons: string) {
  const parts = Object.fromEntries((reasons || '').split(' · ').map(part => {
    const i = part.indexOf(': ')
    return i < 0 ? [part, ''] : [part.slice(0, i), part.slice(i + 2)]
  }))
  return {
    role: parts.Role || '',
    skills: (parts.Skills || '').split(', ').filter(Boolean),
    level: parts.Level || '',
  }
}

export default function ApprovalsPage({ items, busy, profileReady, onApprove, onSkip, onApply, onScan, onView, onProfile, mode, onMode, onRetry, onResume }: Props) {
  const [resumes, setResumes] = useState<ResumeItem[]>([])
  useEffect(() => { api<ResumeItem[]>('/resumes').then(setResumes).catch(() => setResumes([])) }, [items.length])
  const reduced = useReducedMotion()
  const waiting = items.filter(i => i.status === 'READY_FOR_REVIEW')
  const approved = items.filter(i => i.status === 'APPROVED')
  const scanning = busy === 'scan' || busy === 'rescan'

  return <div className="jp-ap">
    <div className="jp-toolbar">
      <button type="button" className="jp-outline-action jp-primary-action" disabled={busy !== null} onClick={() => onScan(false)}>
        <ScanSearch size={17} className={busy === 'scan' ? 'jp-spin' : ''} /> Scan for matches
      </button>
      <button type="button" className="jp-outline-action" disabled={busy !== null} onClick={() => onScan(true)}
        title="Re-check the last 14 days of listings against your current profile">
        <RefreshCw size={16} className={busy === 'rescan' ? 'jp-spin' : ''} /> Re-check with my profile
      </button>
      <span className="jp-ap-pill"><Sparkles size={14} /> Checks new jobs every 5 minutes · up to 10 a day</span>
    </div>

    <div className="jp-ap-mode" role="radiogroup" aria-label="Auto-apply mode">
      <span className="jp-ap-mode-label">Auto-apply</span>
      <div className="jp-ap-mode-options">
        {MODES.map(m => <button key={m.value} type="button" role="radio" aria-checked={mode === m.value}
          className={mode === m.value ? 'on ' + m.value.toLowerCase() : ''} disabled={busy !== null || !mode} onClick={() => onMode(m.value)}>{m.label}</button>)}
      </div>
      <span className="jp-ap-mode-hint">{MODES.find(m => m.value === mode)?.hint || 'Loading…'} Works on company application pages (Greenhouse, Lever, Ashby, Workable, Recruitee) in the cloud and through the Lakshya extension on your computer.</span>
    </div>

    {!profileReady && <div className="jp-ap-setup">
      <UserRound size={20} />
      <span>Lakshya needs your <strong>target roles</strong> and <strong>skills</strong> to know what fits you.</span>
      <button type="button" className="jp-cta" onClick={onProfile}>Complete profile <ArrowUpRight size={15} /></button>
    </div>}

    <section aria-labelledby="jp-ap-waiting">
      <div className="jp-ap-section-head">
        <h2 id="jp-ap-waiting">Waiting for you</h2>
        <span className="jp-ap-count">{waiting.length}</span>
      </div>
      {waiting.length === 0
        ? <div className="jp-ap-empty">
            <span className="jp-ap-empty-icon"><Inbox size={34} /></span>
            <div>
              <h3>{scanning ? 'Checking new listings…' : 'Nothing waiting for you.'}</h3>
              <p>Lakshya checks every new listing against your roles, skills and level, and brings only the closest matches here. You decide what happens next.</p>
            </div>
            <button type="button" className="jp-cta" disabled={busy !== null} onClick={() => onScan(false)}>Scan now <ScanSearch size={16} /></button>
          </div>
        : <div className="jp-ap-grid">
            <AnimatePresence initial={false}>
              {waiting.map(item => {
                const job = item.job
                const reasons = parseReasons(item.matchReasons)
                const working = busy === 'approve-' + item.id || busy === 'skip-' + item.id
                return <motion.article key={item.id} className="jp-ap-card" layout={!reduced}
                  initial={reduced ? false : { opacity: 0, y: 14 }} animate={{ opacity: 1, y: 0 }}
                  exit={reduced ? { opacity: 0 } : { opacity: 0, scale: .96, transition: { duration: .22 } }}>
                  <header>
                    <span className="jp-company-monogram">{(job?.company || '?').slice(0, 1).toUpperCase()}</span>
                    <div><strong>{job?.company || 'Unknown company'}</strong><small>{job?.location || 'Location not stated'}</small></div>
                    <time dateTime={item.createdAt}>{timeAgo(item.createdAt)}</time>
                  </header>
                  <h3>{job?.title || 'Listing no longer available'}</h3>
                  <div className="jp-ap-reasons" aria-label="Why it matched">
                    {reasons.role && <span className="role">{reasons.role}</span>}
                    {reasons.skills.map(skill => <span key={skill} className="skill"><Check size={12} />{skill}</span>)}
                    {reasons.level && <span className="level">Level: {reasons.level}</span>}
                  </div>
                  {job?.snippet && <p>{job.snippet}</p>}
                  <ResumePick item={item} resumes={resumes} busy={busy} onResume={onResume} />
                  <footer>
                    {job && <button type="button" className="jp-ap-link" onClick={() => onView(job)}>Details <ArrowUpRight size={14} /></button>}
                    <button type="button" className="jp-outline-action" disabled={busy !== null} onClick={() => onSkip(item)}><X size={15} /> Skip</button>
                    <button type="button" className="jp-cta" disabled={busy !== null} onClick={() => onApprove(item)}>
                      {working && busy?.startsWith('approve') ? 'Approving…' : 'Approve'} <Check size={16} />
                    </button>
                  </footer>
                </motion.article>
              })}
            </AnimatePresence>
          </div>}
    </section>

    {approved.length > 0 && <section aria-labelledby="jp-ap-approved" className="jp-ap-approved">
      <div className="jp-ap-section-head">
        <h2 id="jp-ap-approved">Approved · ready to apply</h2>
        <span className="jp-ap-count lime">{approved.length}</span>
      </div>
      <div className="jp-ap-list">
        <AnimatePresence initial={false}>
          {approved.map(item => <motion.div key={item.id} className="jp-ap-row" layout={!reduced}
            initial={reduced ? false : { opacity: 0, y: 10 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0 }}>
            <span className="jp-company-monogram">{(item.job?.company || '?').slice(0, 1).toUpperCase()}</span>
            <div><strong>{item.job?.title || 'Listing no longer available'}</strong><small>{item.job?.company || 'Unknown company'} · approved {timeAgo(item.updatedAt)}</small></div>
            <span className={'jp-ap-state ' + applyStatus(item, mode).tone}>{applyStatus(item, mode).text}</span>
            <ResumePick item={item} resumes={resumes} busy={busy} onResume={onResume} compact />
            {['NEEDS_YOU', 'FAILED', 'REVIEW'].includes(item.applyState || '') &&
              <button type="button" className="jp-outline-action" disabled={busy !== null} onClick={() => onRetry(item)}><RefreshCw size={14} /> Try again</button>}
            {!item.autoApplySupported && <CopyDetails />}
            <button type="button" className="jp-cta" disabled={busy !== null || !item.job} onClick={() => onApply(item)}>Apply myself <ArrowUpRight size={16} /></button>
          </motion.div>)}
        </AnimatePresence>
      </div>
    </section>}
  </div>
}

type Details = { name?: string; email?: string; phone?: string; location?: string }
type AppDetails = Record<string, string | null | undefined>
type Answer = { question: string; answer: string }
const DETAIL_LABELS: [string, string][] = [['linkedinUrl', 'LinkedIn'], ['githubUrl', 'GitHub'], ['portfolioUrl', 'Portfolio'],
  ['workAuthorization', 'Work authorisation'], ['noticePeriod', 'Notice period'], ['expectedSalary', 'Expected salary'],
  ['relocation', 'Relocation'], ['yearsExperience', 'Years of experience']]

/** For sites Lakshya cannot fill: your details and saved answers on the clipboard, ready to paste into the form. */
function CopyDetails() {
  const [state, setState] = useState<'idle' | 'busy' | 'done' | 'error'>('idle')
  const copy = async () => {
    setState('busy')
    try {
      const [p, extra, answers] = await Promise.all([api<Details>('/profile'), api<AppDetails>('/profile/application-details').catch(() => ({} as AppDetails)),
        api<Answer[]>('/answers').catch(() => [] as Answer[])])
      const lines = [['Name', p.name], ['Email', p.email], ['Phone', p.phone], ['Location', p.location],
        ...DETAIL_LABELS.map(([k, label]) => [label, extra[k]])].filter(([, v]) => v && String(v).trim()).map(([k, v]) => k + ': ' + String(v).trim())
      const qa = answers.filter(a => a.question && a.answer).map(a => 'Q: ' + a.question.trim() + '\nA: ' + a.answer.trim())
      await navigator.clipboard.writeText([...lines, ...(qa.length ? ['', 'Saved answers', ...qa] : [])].join('\n'))
      setState('done'); setTimeout(() => setState('idle'), 2500)
    } catch { setState('error'); setTimeout(() => setState('idle'), 3000) }
  }
  return <button type="button" className="jp-outline-action" disabled={state === 'busy'} onClick={() => void copy()}
    title="Copies your profile details and saved answers, to paste into the application form">
    {state === 'done' ? <><Check size={14} /> Copied</> : state === 'error' ? 'Could not copy' : <><ClipboardCopy size={14} /> Copy my details</>}
  </button>
}

/** Which résumé auto-apply will send for this job, with a menu to change it (only when there is more than one). */
function ResumePick({ item, resumes, busy, onResume, compact = false }: { item: Approval; resumes: ResumeItem[]; busy: string | null; onResume: (item: Approval, resumeId: number | null) => void; compact?: boolean }) {
  if (!item.resume) return null
  const label = item.resume.label + (item.resume.auto ? ' · best match' : '')
  if (resumes.length < 2) return compact ? null : <div className="jp-ap-resume"><span>Résumé:</span> <strong>{label}</strong></div>
  return <label className={'jp-ap-resume' + (compact ? ' compact' : '')}>
    <span>Résumé:</span>
    <select value={item.resume.auto ? 'auto' : String(item.resume.id)} disabled={busy !== null}
      onChange={e => onResume(item, e.target.value === 'auto' ? null : Number(e.target.value))}>
      <option value="auto">{item.resume.auto ? 'Best match: ' + item.resume.label : 'Best match (let Lakshya pick)'}</option>
      {resumes.map(r => <option key={r.id} value={String(r.id)}>{r.label}</option>)}
    </select>
  </label>
}
