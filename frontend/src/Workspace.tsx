import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { flushSync } from 'react-dom'
import LakshyaLogo from './components/LakshyaLogo'
import IntroSettings from './components/IntroSettings'
import ResumeVersions from './components/ResumeVersions'
import { readIntroMode } from './components/introMode'
import type { FormEvent } from 'react'
import { AnimatePresence, motion, useReducedMotion } from 'framer-motion'
import {
  Activity, ArrowRight, ArrowUpRight, Bookmark, BookmarkCheck, BriefcaseBusiness,
  Check, CheckCircle2, ChevronDown, CircleHelp, ClipboardCheck, Compass,
  FileText, GitBranch, LayoutDashboard, Menu, Moon, Plus, Radar,
  Inbox, RefreshCw, Search, Settings2, ShieldCheck, Sparkles, Sun, Trash2, Upload, X,
} from 'lucide-react'
import { api, json, put, getAccessKey, setAccessKey, AuthError } from './services/api'
import type { Candidate, Source, Job, JobDetail, Application, Stats, AIHealth, Assessment, SyncReport, SystemHealth, Approval, NotificationFeed, ScanResult, AutoApplyMode } from './services/api'
import ApprovalsPage from './components/ApprovalsPage'
import NotificationBell from './components/NotificationBell'
import DevicesPanel from './components/DevicesPanel'
import AnswerBank from './components/AnswerBank'
import JobSiteLinks from './components/JobSiteLinks'
import RecruiterContacts from './components/RecruiterContacts'
import QueueDashboard from './components/QueueDashboard'
import JobContacts from './components/JobContacts'
import './workspace.css'
import './brand.css'
import AuthScreen from './components/AuthScreen'

type Page = 'Overview' | 'Discover' | 'Saved jobs' | 'Approvals' | 'Applications' | 'AI Coach' | 'Profile' | 'Settings'
type Theme = 'dark' | 'light'
type Notification = { kind: 'ok' | 'error'; text: string }
type IconComponent = typeof LayoutDashboard

const navigation: { label: Page; icon: IconComponent; caption: string }[] = [
  { label: 'Overview', icon: LayoutDashboard, caption: 'Command centre' },
  { label: 'Discover', icon: Compass, caption: 'Find real openings' },
  { label: 'Saved jobs', icon: Bookmark, caption: 'Your shortlist' },
  { label: 'Approvals', icon: Inbox, caption: 'Matches waiting for your OK' },
  { label: 'Applications', icon: ClipboardCheck, caption: 'Track each move' },
  { label: 'AI Coach', icon: Sparkles, caption: 'Resume intelligence' },
  { label: 'Profile', icon: FileText, caption: 'Your verified details' },
  { label: 'Settings', icon: Settings2, caption: 'Preferences & sources' },
]
const emptyStats: Stats = { discovered: 0, saved: 0, applications: 0, approvals: 0, interviews: 0 }
const emptyProfile: Candidate = { id: 1, name: '', email: '', phone: '', location: '', skills: '', roles: '', locations: '', summary: '', resumeFilename: '', resumeText: '', discoveryCountry: 'IN', experienceLevel: 'ENTRY' }
const EXPERIENCE_LEVELS: { value: Candidate['experienceLevel']; label: string }[] = [
  { value: 'ENTRY', label: 'Entry level / graduate' }, { value: 'MID', label: 'Mid level' },
  { value: 'SENIOR', label: 'Senior and above' }, { value: 'ANY', label: 'Any level' },
]
const STATUS_LABELS: Record<string, string> = {
  DRAFT: 'Draft', READY_FOR_REVIEW: 'Ready for review', APPROVED: 'Approved',
  OPENED_EXTERNALLY: 'Opened application', SUBMITTED_SELF_REPORTED: 'Submitted (self-reported)',
  INTERVIEW: 'Interview', REJECTED: 'Rejected', WITHDRAWN: 'Withdrawn', SKIPPED: 'Skipped', SUBMITTED_AUTO: 'Submitted automatically',
}
const statusValues = Object.keys(STATUS_LABELS)
function initialTheme(): Theme {
  try { return localStorage.getItem('jobpilot-theme') === 'light' ? 'light' : 'dark' } catch { return 'dark' }
}
function errorText(error: unknown): string { return error instanceof Error ? error.message : 'Something went wrong' }
function formatDate(value: string | null | undefined): string {
  if (!value) return 'Never'
  const time = new Date(value)
  return Number.isNaN(time.getTime()) ? 'Unknown' : time.toLocaleString()
}
/** Company application systems Lakshya reads boards from and can auto-apply on (same list as the backend's AtsLinks). */
const PROVIDERS: { value: string; label: string; hint: string }[] = [
  { value: 'GREENHOUSE', label: 'Greenhouse', hint: 'boards.greenhouse.io/<board>' },
  { value: 'LEVER', label: 'Lever', hint: 'jobs.lever.co/<board>' },
  { value: 'ASHBY', label: 'Ashby', hint: 'jobs.ashbyhq.com/<board>' },
  { value: 'WORKABLE', label: 'Workable', hint: 'apply.workable.com/<board>' },
  { value: 'SMARTRECRUITERS', label: 'SmartRecruiters', hint: 'jobs.smartrecruiters.com/<board>' },
  { value: 'RECRUITEE', label: 'Recruitee', hint: '<board>.recruitee.com' },
]
const providerLabel = (p: string) => PROVIDERS.find(x => x.value === p)?.label || p

function validExternalJobUrl(url: string) {
  try {
    const u = new URL(url)
    const host = u.hostname.toLowerCase()
    return u.protocol === 'https:' && !u.username && !u.password &&
      host.includes('.') && !/^[0-9.]+$/.test(host) && !host.includes(':') &&
      !host.endsWith('.local') && !host.endsWith('.internal') &&
      !host.endsWith('.localhost') && host !== 'localhost'
  } catch { return false }
}

function Workspace() {
  const [access, setAccess] = useState(() => getAccessKey())
  const [accessInput, setAccessInput] = useState('')
  const [accessError, setAccessError] = useState('')
  const [unlocking, setUnlocking] = useState(false)
  const [page, setPage] = useState<Page>('Overview')
  const [theme, setTheme] = useState<Theme>(initialTheme)
  const [introMode, setIntroMode] = useState(readIntroMode)
  const [mobileOpen, setMobileOpen] = useState(false)
  const [notice, setNotice] = useState<Notification | null>(null)
  const [loading, setLoading] = useState(true)
  const [busy, setBusy] = useState<string | null>(null)
  const [profile, setProfile] = useState<Candidate>(emptyProfile)
  const [sources, setSources] = useState<Source[]>([])
  const [jobs, setJobs] = useState<Job[]>([])
  const [applications, setApplications] = useState<Application[]>([])
  const [approvals, setApprovals] = useState<Approval[]>([])
  const [feed, setFeed] = useState<NotificationFeed | null>(null)
  const [autoMode, setAutoMode] = useState<AutoApplyMode | null>(null)
  const [stats, setStats] = useState<Stats>(emptyStats)
  const [ai, setAi] = useState<AIHealth | null>(null)
  const [autoStatus, setAutoStatus] = useState<{lastSuccess:string|null;lastImported:number;lastError:string|null;provider:string}|null>(null)
  const [system, setSystem] = useState<SystemHealth | null>(null)
  const [query, setQuery] = useState('')
  const [sourceProvider, setSourceProvider] = useState('GREENHOUSE')
  const [sourceSlug, setSourceSlug] = useState('')
  const [sourceLabel, setSourceLabel] = useState('')
  const [selectedJob, setSelectedJob] = useState<Job | null>(null)
  const [jobDetail, setJobDetail] = useState<JobDetail | null>(null)
  // Results are tagged with the query that produced them, so stale results are never shown.
  const [searchResults, setSearchResults] = useState<{ q: string; items: Job[] } | null>(null)
  const [assessment, setAssessment] = useState<Assessment | null>(null)
  const [appEditor, setAppEditor] = useState<Application | null>(null)
  const [appNotes, setAppNotes] = useState('')
  const [appEvidence, setAppEvidence] = useState('')
  const [appStatus, setAppStatus] = useState('DRAFT')
  const [searchOpen, setSearchOpen] = useState(false)
  const [jumpQuery, setJumpQuery] = useState('')
  const fileRef = useRef<HTMLInputElement>(null)
  const reducedMotion = useReducedMotion()

  useEffect(() => {
    document.documentElement.dataset.theme = theme
    document.documentElement.style.colorScheme = theme
    try { localStorage.setItem('jobpilot-theme', theme) } catch { /* storage disabled */ }
  }, [theme])

  const refresh = useCallback(async () => {
    if (!getAccessKey()) { setLoading(false); return }
    const outcomes = await Promise.allSettled([
      api<Candidate>('/profile'), api<Source[]>('/sources'),
      api<Job[]>('/jobs'), api<Application[]>('/applications'),
      api<Stats>('/stats'), api<AIHealth>('/ai/health'), api<SystemHealth>('/system/status'),
      api<{lastSuccess:string|null;lastImported:number;lastError:string|null;provider:string}>('/auto-discovery/status'),
      api<Approval[]>('/approvals'), api<NotificationFeed>('/notifications'), api<{ mode: AutoApplyMode }>('/autoapply/mode'),
    ])
    const [p, s, j, a, n, h, sys, auto, ap, nf, am] = outcomes
    if (p.status === 'rejected' && p.reason instanceof AuthError) {
      setAccessKey('');setAccess('');setAccessError('The saved access key is invalid. Sign in again.');setLoading(false);return
    }
    if (p.status === 'fulfilled') setProfile(p.value)
    if (s.status === 'fulfilled') setSources(s.value)
    if (j.status === 'fulfilled') setJobs(j.value)
    if (a.status === 'fulfilled') setApplications(a.value)
    if (n.status === 'fulfilled') setStats(n.value)
    if (h.status === 'fulfilled') setAi(h.value)
    if (auto.status === 'fulfilled') setAutoStatus(auto.value)
    if (ap.status === 'fulfilled') setApprovals(ap.value)
    if (nf.status === 'fulfilled') setFeed(nf.value)
    if (am.status === 'fulfilled') setAutoMode(am.value.mode)
    if (sys.status === 'fulfilled') setSystem(sys.value)
    else setSystem(null)
    setLoading(false)
  }, [])

  useEffect(() => {
    const initial = window.setTimeout(() => { void refresh() }, 0)
    const timer = window.setInterval(() => { void refresh() }, 45000)
    return () => { window.clearTimeout(initial); window.clearInterval(timer) }
  }, [refresh])

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'k') {
        event.preventDefault()
        setSearchOpen(true)
      }
      if (event.key === 'Escape') { setSearchOpen(false); setMobileOpen(false); setSelectedJob(null) }
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [])

  const run = async <T,>(key: string, action: () => Promise<T>, success: string | ((result: T) => string)) => {
    setBusy(key)
    setNotice(null)
    try {
      const result = await action()
      await refresh()
      setNotice({ kind: 'ok', text: typeof success === 'function' ? success(result) : success })
    } catch (error) {
      setNotice({ kind: 'error', text: errorText(error) })
    } finally {
      setBusy(null)
    }
  }
  const navigate = (next: Page) => {
    setPage(next); setMobileOpen(false); setSearchOpen(false); setJumpQuery('')
    setSelectedJob(null); setAssessment(null)
  }
  const changeProfile = (key: keyof Candidate, value: string) => setProfile(current => ({ ...current, [key]: value }))
  const sourceCount = sources.length
  // Search runs in the database (title, company, location and full description), debounced while typing.
  const searchText = query.trim().slice(0, 100)
  useEffect(() => {
    if (!searchText) return
    let cancelled = false
    const timer = window.setTimeout(() => {
      api<Job[]>('/jobs?q=' + encodeURIComponent(searchText))
        .then(items => { if (!cancelled) setSearchResults({ q: searchText, items }) })
        .catch(error => { if (!cancelled) { setSearchResults({ q: searchText, items: [] }); setNotice({ kind: 'error', text: errorText(error) }) } })
    }, 300)
    return () => { cancelled = true; window.clearTimeout(timer) }
  }, [searchText, jobs])
  const searching = searchText !== '' && searchResults?.q !== searchText
  const filteredJobs = useMemo(() => {
    const source = searchText ? (searchResults?.q === searchText ? searchResults.items : []) : jobs
    return source.filter(job => page !== 'Saved jobs' || job.saved)
  }, [searchText, searchResults, jobs, page])
  // The list carries only a snippet; load the full description when a job is opened.
  // A previous job's detail is ignored at render time (id check), so no reset is needed here.
  useEffect(() => {
    if (!selectedJob) return
    let cancelled = false
    api<JobDetail>('/jobs/' + selectedJob.id)
      .then(detail => { if (!cancelled) setJobDetail(detail) })
      .catch(error => { if (!cancelled) setNotice({ kind: 'error', text: errorText(error) }) })
    return () => { cancelled = true }
  }, [selectedJob])
  const hasJob = (id: number) => applications.some(app => app.jobId === id)
  const activeEditorJob = appEditor ? jobs.find(job => job.id === appEditor.jobId) : null

  const createDraft = async (job: Job) => {
    setBusy('draft-' + job.id)
    try {
      const record = await api<Application>('/applications/jobs/' + job.id, { method: 'POST' })
      setAppEditor(record); setAppNotes(record.notes || ''); setAppEvidence(record.evidence || '')
      setAppStatus(record.status)
      await refresh()
      setSelectedJob(null)
    } catch (error) { setNotice({ kind: 'error', text: errorText(error) }) }
    finally { setBusy(null) }
  }

  // ---------- Autopilot approvals ----------
  const waitingCount = approvals.filter(item => item.status === 'READY_FOR_REVIEW').length
  const profileReady = Boolean(profile.roles?.trim() && profile.skills?.trim())
  const isEmptyWorkspace = !loading && stats.discovered===0 && stats.saved===0 && stats.applications===0 && approvals.length===0
  /** Switch theme smoothly: a circle grows from the pressed button where supported, otherwise a quick fade. */
  const changeTheme = (next: 'dark' | 'light', origin?: HTMLElement | null) => {
    if (next === theme) return
    const root = document.documentElement
    const doc = document as Document & { startViewTransition?: (update: () => void) => unknown }
    const reduce = matchMedia('(prefers-reduced-motion: reduce)').matches
    if (!reduce && doc.startViewTransition) {
      const r = origin?.getBoundingClientRect()
      const x = r ? r.left + r.width / 2 : innerWidth / 2, y = r ? r.top + r.height / 2 : 0
      root.style.setProperty('--vt-x', x + 'px'); root.style.setProperty('--vt-y', y + 'px')
      root.style.setProperty('--vt-r', Math.hypot(Math.max(x, innerWidth - x), Math.max(y, innerHeight - y)) + 'px')
      doc.startViewTransition(() => { flushSync(() => setTheme(next)); root.dataset.theme = next })
      return
    }
    if (!reduce) { root.classList.add('theme-fade'); setTimeout(() => root.classList.remove('theme-fade'), 450) }
    setTheme(next)
  }
  const findJobs = () => void run('auto-refresh', async () => {
    const report=await api<{error:string|null;skipped:boolean;message:string|null}>('/auto-discovery/refresh',{method:'POST'})
    if(report.error)throw new Error(report.error)
    return report
  }, report => report.message || 'Automatic discovery refreshed.')
  const approveItem = (item: Approval) => void run('approve-' + item.id, () => api<Approval>('/approvals/' + item.id + '/approve', { method: 'POST' }),
    'Approved. It is waiting under "Ready to apply" whenever you are.')
  const skipItem = (item: Approval) => void run('skip-' + item.id, () => api<Approval>('/approvals/' + item.id + '/skip', { method: 'POST' }),
    'Skipped. Lakshya will not suggest this job again.')
  const applyItem = (item: Approval) => {
    if (!item.job) return
    openListing(item.job) // open synchronously so the browser does not block the new tab
    void run('apply-' + item.id, () => api<Approval>('/approvals/' + item.id + '/opened', { method: 'POST' }),
      'Application opened. Mark it submitted in Applications once you have sent it.')
  }
  const scanMatches = (rescan: boolean) => void run(rescan ? 'rescan' : 'scan',
    () => api<ScanResult>('/approvals/scan' + (rescan ? '?rescan=true' : ''), { method: 'POST' }), result => result.message)
  const changeAutoMode = (mode: AutoApplyMode) => void run('mode', () => api<{ mode: AutoApplyMode }>('/autoapply/mode', put({ mode })),
    mode === 'OFF' ? 'Auto-apply is off.' : mode === 'PRACTICE' ? 'Practice mode: forms are filled, never submitted.' : 'Auto-submit is on for approved jobs.')
  const chooseResume = (item: Approval, resumeId: number | null) => void run('resume-' + item.id,
    () => api('/approvals/' + item.id + '/resume', json({ resumeId })), resumeId === null ? 'Lakshya will pick the best-matching résumé.' : 'Résumé chosen for this job.')
  const retryAutoApply = (item: Approval) => void run('retry-' + item.id, () => api('/autoapply/' + item.id + '/retry', { method: 'POST' }), 'Queued again for auto-apply.')
  const markNotificationsRead = () => {
    void api<void>('/notifications/read-all', { method: 'POST' })
      .then(() => setFeed(current => current ? { unread: 0, items: current.items.map(n => n.readAt ? n : { ...n, readAt: new Date().toISOString() }) } : current))
      .catch(() => { /* the badge simply stays until the next refresh */ })
  }
  const openFromNotification = (link: string) => {
    const target = navigation.find(item => item.label === link)
    if (target) navigate(target.label)
  }

  const openListing = (job: Job) => {
    if (!validExternalJobUrl(job.url)) {
      setNotice({ kind: 'error', text: 'The application URL was not recognized as a supported provider URL.' })
      return
    }
    window.open(job.url, '_blank', 'noopener,noreferrer')
  }
  const matchJob = async (job: Job) => {
    setBusy('match-' + job.id); setAssessment(null); setNotice(null)
    try { setAssessment(await api<Assessment>('/ai/match/' + job.id, { method: 'POST' })) }
    catch (error) { setNotice({ kind: 'error', text: errorText(error) }) }
    finally { setBusy(null) }
  }

  const googleClientId = import.meta.env.VITE_GOOGLE_CLIENT_ID
  const acceptCredential = useCallback(async (value: string) => {
    setUnlocking(true);setAccessError('')
    setAccessKey(value)
    try {
      await api<Candidate>('/profile')
      setAccess(value);setAccessInput('');void refresh()
    } catch (err) {
      setAccessKey('')
      setAccessError(errorText(err))
      throw err
    } finally {setUnlocking(false)}
  },[refresh])
  const unlock = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    const value=accessInput.trim()
    if(!value){setAccessError('Enter your access key.');return}
    try {await acceptCredential(value)}catch{/* error is shown in the login form */}
  }
  if (!access) {
    return <AuthScreen google={Boolean(googleClientId)} busy={unlocking} error={accessError}
      accessInput={accessInput} onAccessInput={setAccessInput} onSubmitKey={e=>void unlock(e)} onCredential={acceptCredential}/>
  }
  return (
    <div className="jp-shell">
      {mobileOpen && <button type="button" className="jp-mobile-scrim" aria-label="Close menu" onClick={() => setMobileOpen(false)} />}
      <aside className={'jp-sidebar ' + (mobileOpen ? 'open' : '')}>
        <button type="button" className="jp-logo" onClick={() => navigate('Overview')}>
          <LakshyaLogo size={36} tile={false} theme={theme} animated decorative />
          <span className="jp-wordmark">lakshya</span>
          <small>V0.3</small>
        </button>
        <div className="jp-nav-label">THE WORKSPACE</div>
        <nav aria-label="Main navigation" className="jp-navigation">
          {navigation.map(({ label, icon: Icon }) => (
            <button type="button" key={label} className={'jp-nav-item ' + (page === label ? 'active' : '')} onClick={() => navigate(label)} aria-current={page === label ? 'page' : undefined}>
              {page === label && <motion.span layoutId="jp-active" className="jp-nav-back" transition={{ type: 'spring', stiffness: 340, damping: 34 }} />}
              <Icon size={19} /> <span>{label}</span>
              {label === 'Approvals' && waitingCount > 0 && <span className="jp-nav-badge" aria-label={waitingCount + ' waiting'}>{waitingCount}</span>}
              {page === label && <span className="jp-active-dot" />}
            </button>
          ))}
        </nav>
        <div className="jp-sidebar-foot">
          <a className="jp-repository" href="https://github.com/ShivarajNKengannavar/Lakshya" target="_blank" rel="noopener noreferrer"><GitBranch size={17} /> Code repository <ArrowUpRight size={14}/></a>
          <button type="button" className="jp-user" onClick={() => navigate('Profile')}>
            <span className="jp-avatar">{profile.name?.charAt(0).toUpperCase() || 'S'}</span>
            <span><strong>{profile.name || 'Your profile'}</strong><small>Local-first workspace</small></span>
            <ChevronDown size={15}/>
          </button>
        </div>
      </aside>

      <div className="jp-area">
        <header className="jp-topbar">
          <div className="jp-top-left">
            <button type="button" className="jp-icon jp-hamburger" aria-label="Open navigation" onClick={() => setMobileOpen(true)}><Menu size={20}/></button>
            <span>Workspace <span className="jp-crumb">/</span> <strong>{page}</strong></span>
          </div>
          <div className="jp-top-right">
            <span className={'jp-health ' + (system?.backend === 'UP' ? 'up' : 'down')}><span/> {loading ? 'Connecting' : system?.backend === 'UP' ? 'Backend connected' : 'Backend unavailable'}</span>
            <button type="button" className="jp-search-trigger" onClick={() => setSearchOpen(true)}><Search size={17}/> <span>Jump to page</span><kbd>Ctrl K</kbd></button>
            <button type="button" className="jp-icon" title="Refresh workspace" aria-label="Refresh workspace" onClick={() => void refresh()}><RefreshCw size={18}/></button>
            <button type="button" className="jp-icon" title="Switch theme" aria-label="Switch theme" onClick={e => changeTheme(theme === 'dark' ? 'light' : 'dark', e.currentTarget)}>{theme === 'dark' ? <Sun size={20}/> : <Moon size={20}/>}</button>
            <button type="button" className="jp-icon" title="Lock private workspace" aria-label="Lock private workspace" onClick={() => {setAccessKey('');setAccess('');setProfile(emptyProfile);setJobs([]);setApplications([]);setApprovals([]);setFeed(null)}}><ShieldCheck size={19}/></button>
            <NotificationBell feed={feed} onMarkRead={markNotificationsRead} onSelect={openFromNotification}/>
          </div>
        </header>
        <main className="jp-main">
          <AnimatePresence mode="wait">
            <motion.div key={page} initial={reducedMotion ? false : { opacity: 0, y: 13 }} animate={{ opacity: 1, y: 0 }} exit={reducedMotion ? {} : { opacity: 0, y: -8 }} transition={{ duration: reducedMotion ? 0 : .25 }}>
              {page === 'Overview' && <>
                <div className="jp-intro"><div><div className="jp-eyebrow">WORKSPACE / 001</div><h1>Make your <span className="jp-marker">next move<i>.</i></span></h1><p>One home for the opportunities you're building toward.</p></div><span className="jp-small-label">YOUR CAREER COMMAND CENTRE</span></div>
                <section className="jp-hero">
                  <div className="jp-hero-copy"><div className="jp-eyebrow">LOCAL-FIRST CAREER INTELLIGENCE</div><h2>Ambition.<br/>Meet your <span>advantage.</span></h2><p>Discover real openings, match honestly, and track every step.</p><button type="button" className="jp-cta" onClick={() => navigate('Discover')}>Explore opportunities <ArrowUpRight size={19}/></button></div>
                  <div className="jp-orbit" aria-hidden="true"><div className="jp-orbit-core"/><span/><span/><span/><span/></div>
                  <div className="jp-hero-index">LAKSHYA / 2026</div>
                </section>
                {isEmptyWorkspace ? <Onboarding profileDone={Boolean(profile.name?.trim() && profile.resumeFilename)} rolesDone={profileReady}
                  scanDone={stats.discovered>0} busy={busy==='auto-refresh'} onProfile={() => navigate('Profile')} onScan={findJobs}/> : <>
                <div className="jp-section-title"><div><div className="jp-eyebrow">REAL NUMBERS ONLY</div><h2>Career snapshot</h2></div><span>Synced from your local database</span></div>
                <div className="jp-stats">
                  <Stat icon={Radar} name="Jobs discovered" value={stats.discovered} subtitle={sourceCount ? 'From connected feeds' : 'Public feeds & connected sources'} featured />
                  <Stat icon={Bookmark} name="Saved jobs" value={stats.saved} subtitle="Your opportunity shortlist" />
                  <Stat icon={ClipboardCheck} name="Applications tracked" value={stats.applications} subtitle="Self-reported submissions" />
                  <Stat icon={BriefcaseBusiness} name="Interviews" value={stats.interviews} subtitle="Records marked interview" />
                </div></>}
                <div className={'jp-overview-bottom' + (isEmptyWorkspace ? ' single' : '')}>
                  {!isEmptyWorkspace && <section className="jp-panel"><div className="jp-panel-heading"><div><div className="jp-eyebrow">PIPELINE</div><h3>Your next actions</h3></div><span className="jp-soft-tag">LIVE</span></div><div className="jp-step-grid">
                    <ActionStep icon={FileText} title="Build your profile" body={profile.name || profile.skills ? 'Profile details available' : 'Add your genuine details and resume'} action={() => navigate('Profile')}/>
                    <ActionStep icon={Compass} title="Automatic job discovery" body={sourceCount + ' optional company sources configured'} action={() => navigate('Discover')}/>
                    <ActionStep icon={ShieldCheck} title="Review applications" body={stats.approvals + ' items awaiting review'} action={() => navigate('Applications')}/>
                  </div></section>}
                  <section className="jp-panel"><div className="jp-panel-heading"><div><div className="jp-eyebrow">SYSTEM PULSE</div><h3>Under the hood</h3></div><Activity size={20} className="jp-lime"/></div>
                    <HealthRow name="Spring Boot API" value={system?.backend === 'UP' ? 'Connected' : 'Unavailable'} good={system?.backend === 'UP'}/>
                    <HealthRow name="PostgreSQL database" value={system?.database === 'UP' ? 'Connected' : 'Unverified'} good={system?.database === 'UP'}/>
                    <HealthRow name={aiName(ai)+' · '+(ai?.model || 'qwen2.5:1.5b')} value={ai?.connected ? 'Available' : 'Not set up · optional'} good={!!ai?.connected} optional/>
                    <div className="jp-footnote"><CircleHelp size={15}/> Connectivity is checked locally and refreshed periodically.</div>
                  </section>
                </div>
              </>}
              {(page === 'Discover' || page === 'Saved jobs') && <>
                <PageHeading index={page === 'Discover' ? '002' : '003'} eyebrow={page === 'Discover' ? 'OPPORTUNITY RADAR' : 'YOUR SHORTLIST'} title={page === 'Discover' ? 'Find your opening.' : 'Worth a second look.'} subtitle="Discover remote opportunities automatically from public job feeds, plus optional company boards."/>
                <div className="jp-toolbar">
                  <div className="jp-query"><Search size={19}/><input aria-label="Search jobs" placeholder="Search jobs, companies, locations..." value={query} onChange={e=>setQuery(e.target.value)}/>{query && <button type="button" onClick={()=>setQuery('')} aria-label="Clear search"><X size={16}/></button>}</div>
                  <button type="button" className="jp-outline-action jp-primary-action" onClick={findJobs} disabled={busy!==null}><RefreshCw size={17} className={busy==='auto-refresh'?'jp-spin':''}/> Find jobs automatically</button>
                  <button type="button" className="jp-outline-action" onClick={() => navigate('Settings')}><Plus size={17}/> Optional sources ({sourceCount})</button>
                </div>
                <div className="jp-explainer"><Radar size={20}/><span>Lakshya searches public remote-job listings using your target roles. No company links are required. {autoStatus?.lastSuccess ? 'Last feed refresh: '+formatDate(autoStatus.lastSuccess) : 'Automatic discovery starts when the backend is running.'} {autoStatus?.lastError || ''}</span></div>
                {page === 'Discover' && <JobSiteLinks profile={profile} onEditProfile={() => navigate('Profile')}/>}
                <div className="jp-results-bar"><strong>{searching ? 'Searching...' : filteredJobs.length + ' opportunities'}</strong><span>{page==='Saved jobs'?'Saved by you':'Most recently discovered first'}</span></div>
                {filteredJobs.length===0 && !searching ? <EmptyState icon={Compass} title={query?'No matches found.':'Your opportunity radar is clear.'} subtitle={query?'Try a different keyword.':'Choose Find jobs automatically. Lakshya searches public remote listings using your preferred roles.'} action="Set job preferences" onAction={()=>navigate('Profile')}/> :
                  <div className="jp-jobs">{filteredJobs.map(job=><JobCard key={job.id} job={job} busy={busy} tracked={hasJob(job.id)} onView={()=>{setSelectedJob(job);setAssessment(null)}} onBookmark={()=>void run('save-'+job.id,()=>api<Job>('/jobs/'+job.id+'/saved',put({saved:!job.saved})),job.saved?'Removed from saved jobs.':'Saved to shortlist.')}/>)}</div>}
              </>}
              {page === 'Approvals' && <>
                <PageHeading index="004" eyebrow="SHORTLIST / APPROVALS" title="Approve your next move." subtitle="Lakshya shortlists new openings that match your profile. Nothing is sent until you approve it and submit the application yourself."/>
                <ApprovalsPage items={approvals} busy={busy} profileReady={profileReady} onApprove={approveItem} onSkip={skipItem} onApply={applyItem}
                  onScan={scanMatches} onView={job=>{setSelectedJob(job);setAssessment(null)}} onProfile={()=>navigate('Profile')}
                  mode={autoMode} onMode={changeAutoMode} onRetry={retryAutoApply} onResume={chooseResume}/>
              </>}
              {page === 'Applications' && <>
                <PageHeading index="005" eyebrow="THE PIPELINE" title="Track every move." subtitle="Your application records are persistent. A submission is only self-reported after you add evidence."/>
                <div className="jp-application-summary"><span className="featured"><strong>{applications.length}</strong> tracked records</span><span><strong>{stats.approvals}</strong> ready for review</span><span><strong>{stats.interviews}</strong> interviews</span></div>
                {applications.length===0 ? <EmptyState icon={ClipboardCheck} title="No applications recorded yet." subtitle="Open a real listing, create a draft and track the process. Lakshya does not secretly send applications." action="Discover jobs" onAction={()=>navigate('Discover')}/> :
                <div className="jp-application-list">
                  {applications.map(app=>{const job=jobs.find(j=>j.id===app.jobId);return <div className="jp-app-row" key={app.id}>
                    <span className="jp-company-monogram">{(job?.company||'?').slice(0,1).toUpperCase()}</span>
                    <div className="jp-app-summary"><strong>{job?.title||'Job no longer in feed'}</strong><small>{job?.company||'Unknown company'} · Updated {formatDate(app.updatedAt)}</small></div>
                    <span className="jp-status">{STATUS_LABELS[app.status]||app.status}</span>
                    <button type="button" className="jp-outline-action" onClick={()=>{setAppEditor(app);setAppStatus(app.status);setAppNotes(app.notes||'');setAppEvidence(app.evidence||'')}}>Update <ArrowUpRight size={15}/></button>
                  </div>})}
                </div>}
              </>}
              {page === 'AI Coach' && <>
                <PageHeading index="006" eyebrow="INTELLIGENCE, NOT INVENTION" title="Think before you apply." subtitle="Model reasoning grounded in your profile and the job description."/>
                <div className="jp-ai-banner"><Sparkles size={35}/><div><strong>{ai?.model || 'Ollama model'}</strong><p>{aiHint(ai)} Lakshya never fabricates your experience or guarantees an ATS score.</p></div><span className={'jp-status '+(ai?.connected?'jp-green':'')}>{ai?.connected?'Model available':'Model unavailable'}</span></div>
                <div className="jp-ai-grid">
                  <div className="jp-panel"><div className="jp-eyebrow">HOW TO USE</div><h3>Grounded job assessments</h3><p>Pick an imported job, open its details and choose "Analyze with AI". Lakshya compares the role with your actual skills and resume text, identifying evidence gaps rather than inventing percentages.</p><button type="button" className="jp-cta" onClick={()=>navigate('Discover')}>Explore jobs <ArrowUpRight size={16}/></button></div>
                  <div className="jp-panel"><div className="jp-eyebrow">GUARDRAILS</div><h3>Human approval stays in control.</h3><p>Lakshya will never solve assessments, bypass CAPTCHAs or claim to have submitted an application. External applications remain your responsibility until a supported, auditable submission method exists.</p><button type="button" className="jp-outline-action" onClick={()=>navigate('Profile')}>Review profile <ArrowRight size={16}/></button></div>
                </div>
              </>}
              {page === 'Profile' && <>
                <PageHeading index="007" eyebrow="YOUR REAL EXPERIENCE" title="Your story, in detail." subtitle="These local details help AI match jobs accurately. Never include credentials or secrets."/>
                <div className="jp-profile-grid">
                  <form className="jp-panel jp-form" onSubmit={e=>{e.preventDefault();void run('profile',()=>api<Candidate>('/profile',put({name:profile.name,email:profile.email,phone:profile.phone,location:profile.location,skills:profile.skills,roles:profile.roles,locations:profile.locations,summary:profile.summary,discoveryCountry:profile.discoveryCountry,experienceLevel:profile.experienceLevel})),'Profile saved.')}}>
                    <div className="jp-eyebrow">CANDIDATE PROFILE</div><h3>Make it accurate.</h3>
                    <div className="jp-form-columns">
                      <Field name="Full name" value={profile.name} onChange={v=>changeProfile('name',v)} placeholder="Your name"/>
                      <Field name="Email" value={profile.email} onChange={v=>changeProfile('email',v)} placeholder="you@example.com" inputType="email"/>
                      <Field name="Phone" value={profile.phone} onChange={v=>changeProfile('phone',v)} placeholder="Optional"/>
                      <Field name="Current location" value={profile.location} onChange={v=>changeProfile('location',v)} placeholder="City, state"/>
                      <Field name="Target roles" value={profile.roles} onChange={v=>changeProfile('roles',v)} placeholder="Software Engineer, Java Developer"/>
                      <Field name="Target locations" value={profile.locations} onChange={v=>changeProfile('locations',v)} placeholder="Bengaluru, Remote"/>
                      <label className="jp-field"><span>Discovery country</span><input value={profile.discoveryCountry||''} maxLength={2} onChange={e=>changeProfile('discoveryCountry',e.target.value.replace(/[^a-z]/gi,'').toUpperCase())} placeholder="IN"/><small>Two-letter code, e.g. IN, US, GB. Leave blank for worldwide remote roles.</small></label>
                      <label className="jp-field"><span>Experience level</span><select value={profile.experienceLevel||'ENTRY'} onChange={e=>changeProfile('experienceLevel',e.target.value)}>{EXPERIENCE_LEVELS.map(l=><option key={l.value} value={l.value}>{l.label}</option>)}</select><small>Automatic discovery keeps listings tagged at this level.</small></label>
                    </div>
                    <label className="jp-field"><span>Verified skills (comma separated)</span><textarea rows={3} maxLength={1000} value={profile.skills} onChange={e=>changeProfile('skills',e.target.value)} placeholder="Java, Spring Boot, PostgreSQL..."/></label>
                    <label className="jp-field"><span>Professional summary</span><textarea rows={4} maxLength={3000} value={profile.summary} onChange={e=>changeProfile('summary',e.target.value)} placeholder="Describe work you've actually done, projects, and career direction..."/></label>
                    <button type="submit" className="jp-cta" disabled={busy!==null}>{busy==='profile'?'Saving...':'Save profile'} <Check size={17}/></button>
                  </form>
                  <section className="jp-panel jp-panel-cobalt jp-resume-card"><div className="jp-eyebrow">YOUR RESUME</div><h3>Bring the real evidence.</h3><p>Upload a text-based PDF. The PDF and its text are stored only in your own Lakshya database, so auto-apply can attach it to jobs you approve. Upload it again if you added it before this change.</p>
                    <input ref={fileRef} type="file" accept="application/pdf,.pdf" hidden onChange={e=>{
                      const file=e.target.files?.[0];if(!file)return;
                      if(file.size>10_000_000){setNotice({kind:'error',text:'PDF must be smaller than 10 MB'});return}
                      const body=new FormData();body.append('file',file)
                      void run('resume',()=>api('/profile/resume',{method:'POST',body}),'Resume text extracted and saved locally.')
                      e.target.value=''
                    }}/>
                    <div className="jp-upload-zone"><FileText size={35}/><strong>{profile.resumeFilename||'No resume uploaded'}</strong><small>{profile.resumeFilename?'Text extracted and available for matching':'PDF up to 10 MB · Max 25 pages · Selectable text only'}</small></div>
                    <button type="button" className="jp-outline-action" disabled={busy!==null} onClick={()=>fileRef.current?.click()}><Upload size={17}/> {busy==='resume'?'Processing PDF...':'Upload PDF resume'}</button>
                    {profile.resumeFilename && <button type="button" className="jp-danger-link" disabled={busy!==null} onClick={()=>void run('remove-resume',()=>api<void>('/profile/resume',{method:'DELETE'}),'Resume text removed.') }><Trash2 size={15}/> Remove stored resume text</button>}
                    <div className="jp-privacy-note"><ShieldCheck size={17}/> Only the signed-in owner can read this workspace. Resume text is stored in your PostgreSQL database; never include passwords or secrets.</div>
                  </section>
                </div>
                <ResumeVersions onChanged={() => void refresh()}/>
                <AnswerBank/>
              </>}
              {page === 'Settings' && <>
                <PageHeading index="008" eyebrow="CONTROL THE SYSTEM" title="Your workspace. Your rules." subtitle="Design preferences, job board sources and transparent system checks."/>
                <div className="jp-settings-grid">
                  <section className="jp-panel"><div className="jp-eyebrow">APPEARANCE</div><h3>The right atmosphere.</h3><p>Distinctive, contrast-conscious design. Your choice is saved in this browser.</p><div className="jp-theme-options"><button type="button" className={theme==='dark'?'selected':''} onClick={e=>changeTheme('dark',e.currentTarget)}><Moon size={20}/> Ink edition {theme==='dark'&&<Check size={16}/>}</button><button type="button" className={theme==='light'?'selected':''} onClick={e=>changeTheme('light',e.currentTarget)}><Sun size={20}/> Daylight edition {theme==='light'&&<Check size={16}/>}</button></div><IntroSettings mode={introMode} onChange={setIntroMode}/></section>
                  <section className="jp-panel jp-panel-cobalt"><div className="jp-eyebrow">SYSTEM STATUS</div><h3>Connections.</h3><HealthRow name="Spring Boot" value={system?.backend==='UP'?'Connected':'Unavailable'} good={system?.backend==='UP'}/><HealthRow name="PostgreSQL" value={system?.database==='UP'?'Connected':'Unverified'} good={system?.database==='UP'}/><HealthRow name={aiName(ai)} value={ai?.connected?'Connected':'Not set up · optional'} good={!!ai?.connected} optional/><button type="button" className="jp-outline-action" onClick={()=>void refresh()}><RefreshCw size={16}/> Refresh health</button></section>
                </div>
                <DevicesPanel/>
                <QueueDashboard/>
                <RecruiterContacts/>
                <section className="jp-panel jp-sources-panel"><div className="jp-panel-heading"><div><div className="jp-eyebrow">OFFICIAL JOB BOARDS</div><h3>Discover from your chosen companies.</h3></div><span className="jp-soft-tag">{sourceCount} CONNECTED</span></div>
                  <p>Lakshya adds boards by itself when it sees companies hiring for your roles (marked "Found automatically"). To add one yourself, pick the system the company uses and type the board name from its careers link, for example <b>{PROVIDERS.find(p=>p.value===sourceProvider)?.hint}</b>. Only official public job lists are read.</p>
                  <form className="jp-source-form" onSubmit={e=>{e.preventDefault();void run('add-source',async()=>{
                    await api<Source>('/sources',json({provider:sourceProvider,slug:sourceSlug,label:sourceLabel}))
                    setSourceSlug('');setSourceLabel('')
                  },'Source added. Choose Sync to retrieve its current listings.')}}>
                    <label className="jp-field"><span>Provider</span><select value={sourceProvider} onChange={e=>setSourceProvider(e.target.value)}>{PROVIDERS.map(p=><option key={p.value} value={p.value}>{p.label}</option>)}</select></label>
                    <Field name="Board name" value={sourceSlug} onChange={setSourceSlug} placeholder="e.g. gitlab" required/>
                    <Field name="Company label" value={sourceLabel} onChange={setSourceLabel} placeholder="Company name (optional)"/>
                    <button type="submit" className="jp-cta" disabled={busy!==null||!sourceSlug.trim()}><Plus size={17}/> Add source</button>
                  </form>
                  {sources.length===0?<div className="jp-no-sources">No sources configured. Add a company board to begin.</div>:
                    <div className="jp-source-list">{sources.map(source=><div className="jp-source-row" key={source.id}><span className="jp-source-icon">{providerLabel(source.provider).slice(0,1)}</span><div><strong>{source.label||source.slug}{source.autoAdded&&<em className="jp-source-auto">Found automatically</em>}</strong><small>{providerLabel(source.provider)} · {source.slug} · Synced {formatDate(source.lastSync)}</small>{source.lastError&&<small className="jp-source-error">{source.lastError}</small>}</div><div className="jp-source-actions"><button type="button" className="jp-outline-action" disabled={busy!==null} onClick={()=>void run('sync-'+source.id,()=>api('/sources/'+source.id+'/sync',{method:'POST'}),'Source synchronization finished. Check last error if listings are missing.')}><RefreshCw size={15}/> Sync</button><button type="button" className="jp-icon" aria-label={'Remove '+source.label} disabled={busy!==null} onClick={()=>void run('delete-'+source.id,()=>api('/sources/'+source.id,{method:'DELETE'}),'Source removed. Previously imported jobs are preserved.')}><Trash2 size={17}/></button></div></div>)}</div>}
                  <button type="button" className="jp-outline-action" disabled={busy!==null||sources.length===0} onClick={()=>void run('sync-all',()=>api<SyncReport[]>('/sources/sync',{method:'POST'}),'All available sources refreshed.')}><RefreshCw size={17}/> Sync all sources</button>
                </section>
              </>}
            </motion.div>
          </AnimatePresence>
          <footer className="jp-footer"><span>BUILD WHAT'S NEXT.</span><span>LAKSHYA / LOCAL-FIRST BETA</span></footer>
        </main>
      </div>

      {notice && <div className={'jp-toast '+(notice.kind==='error'?'error':'ok')} role="status"><span>{notice.kind==='error'?<CircleHelp size={17}/>:<CheckCircle2 size={17}/>}</span>{notice.text}<button type="button" aria-label="Dismiss notification" onClick={()=>setNotice(null)}><X size={15}/></button></div>}

      <AnimatePresence>
        {selectedJob && <div className="jp-modal-backdrop" onMouseDown={()=>{setSelectedJob(null);setAssessment(null)}}><motion.section className="jp-modal jp-job-modal" role="dialog" aria-modal="true" aria-label="Job details" onMouseDown={e=>e.stopPropagation()} initial={{opacity:0,y:24}} animate={{opacity:1,y:0}} exit={{opacity:0,y:16}} transition={{duration:.2}}>
          <button type="button" className="jp-modal-close jp-icon" onClick={()=>{setSelectedJob(null);setAssessment(null)}} aria-label="Close details"><X size={20}/></button>
          <div className="jp-eyebrow">OPPORTUNITY / {selectedJob.source}</div><h2>{selectedJob.title}</h2><p>{selectedJob.company} · {selectedJob.location}</p>
          <div className="jp-modal-actions">
            <button type="button" className="jp-cta" onClick={()=>openListing(selectedJob)}>Open official application <ArrowUpRight size={17}/></button>
            <button type="button" className="jp-outline-action" disabled={busy!==null} onClick={()=>void createDraft(selectedJob)}><ClipboardCheck size={16}/>{hasJob(selectedJob.id)?'Edit application':'Create draft'}</button>
            <button type="button" className="jp-outline-action" disabled={busy!==null||!ai?.connected} title={ai?.connected?undefined:aiHint(ai)} onClick={()=>void matchJob(selectedJob)}><Sparkles size={16}/>{busy==='match-'+selectedJob.id?'Analyzing...':'Analyze with AI'}</button>
          </div>
          {!ai?.connected && <p className="jp-ai-offline">{aiHint(ai)}</p>}
          {busy==='match-'+selectedJob.id && <p className="jp-ai-wait" role="status">Reading the job against your profile. Small local models can take a minute or two; keep this window open.</p>}
          {assessment && <div className="jp-assessment"><span className="jp-eyebrow">AI ASSESSMENT · {assessment.model}</span><p>{assessment.result}</p></div>}
          <JobContacts key={selectedJob.id} jobId={selectedJob.id} company={selectedJob.company}/>
          <div className="jp-description"><div className="jp-eyebrow">PUBLISHED DESCRIPTION</div><p>{jobDetail?.id===selectedJob.id ? (jobDetail.description||'No description included by this provider. Open the listing for more details.') : 'Loading description...'}</p></div>
          <div className="jp-modal-footnote">External jobs open in your browser. No application is submitted by this action.</div>
        </motion.section></div>}
        {appEditor && <div className="jp-modal-backdrop" onMouseDown={()=>setAppEditor(null)}><motion.section className="jp-modal jp-editor-modal" role="dialog" aria-modal="true" aria-label="Application tracking" onMouseDown={e=>e.stopPropagation()} initial={{opacity:0,y:24}} animate={{opacity:1,y:0}} exit={{opacity:0,y:16}}>
          <button type="button" className="jp-modal-close jp-icon" onClick={()=>setAppEditor(null)} aria-label="Close editor"><X size={20}/></button>
          <div className="jp-eyebrow">APPLICATION RECORD</div><h2>{activeEditorJob?.title||'Application'} </h2><p>{activeEditorJob?.company||'Saved application record'}</p>
          <form className="jp-form jp-editor-form" onSubmit={e=>{e.preventDefault();void run('update-app',async()=>{await api<Application>('/applications/'+appEditor.id,put({status:appStatus,notes:appNotes,evidence:appEvidence}));setAppEditor(null)},'Application record updated.')}}>
            <label className="jp-field"><span>Current status</span><select value={appStatus} onChange={e=>setAppStatus(e.target.value)}>{statusValues.map(value=><option key={value} value={value}>{STATUS_LABELS[value]}</option>)}</select></label>
            <label className="jp-field"><span>Notes</span><textarea rows={4} maxLength={3000} value={appNotes} onChange={e=>setAppNotes(e.target.value)} placeholder="Questions to review, interview date, next action..."/></label>
            <label className="jp-field"><span>Submission confirmation / evidence</span><input value={appEvidence} maxLength={1800} onChange={e=>setAppEvidence(e.target.value)} placeholder="Confirmation ID or your reference"/><small>Required when marking a submission self-reported.</small></label>
            <button type="submit" disabled={busy!==null} className="jp-cta">Save application record <Check size={17}/></button>
          </form>
          {activeEditorJob&&<button type="button" className="jp-outline-action" onClick={()=>openListing(activeEditorJob)}>Open official listing <ArrowUpRight size={15}/></button>}
        </motion.section></div>}
        {searchOpen && <div className="jp-modal-backdrop jp-jump-backdrop" onMouseDown={()=>setSearchOpen(false)}><motion.section className="jp-jump" role="dialog" aria-modal="true" aria-label="Quick navigation" onMouseDown={e=>e.stopPropagation()} initial={{opacity:0,y:-12}} animate={{opacity:1,y:0}} exit={{opacity:0,y:-12}}>
          <div className="jp-jump-input"><Search size={19}/><input autoFocus placeholder="Where would you like to go?" value={jumpQuery} onChange={e=>setJumpQuery(e.target.value)}/><button type="button" aria-label="Close navigation" onClick={()=>setSearchOpen(false)}><X size={19}/></button></div>
          <div className="jp-jump-results">{navigation.filter(x=>x.label.toLowerCase().includes(jumpQuery.toLowerCase())).map(({label,icon:Icon,caption})=><button type="button" key={label} onClick={()=>navigate(label)}><Icon size={18}/><span><strong>{label}</strong><small>{caption}</small></span><ArrowUpRight size={16}/></button>)}</div>
        </motion.section></div>}
      </AnimatePresence>
    </div>
  )
}
function Stat({ icon: Icon, name, value, subtitle, featured=false }: { icon: IconComponent; name: string; value: number; subtitle: string; featured?: boolean }) {
  return <motion.article className={'jp-stat '+(featured?'featured':'')} whileHover={{y:-4}} transition={{duration:.2}}><div className="jp-stat-top"><Icon size={22}/><ArrowUpRight size={17}/></div><strong>{(value ?? 0).toLocaleString()}<span>.</span></strong><h3>{name}</h3><small>{subtitle}</small></motion.article>
}
function Onboarding({profileDone,rolesDone,scanDone,busy,onProfile,onScan}:{profileDone:boolean;rolesDone:boolean;scanDone:boolean;busy:boolean;onProfile:()=>void;onScan:()=>void}){
  const steps=[
    {done:profileDone,title:'Build your profile',body:'Add your name, skills and resume, so every match is based on your real experience.',label:'Add details',action:onProfile},
    {done:rolesDone,title:'Set your target roles',body:'Tell Lakshya which roles and skills you want. Only jobs that fit come through.',label:'Choose roles',action:onProfile},
    {done:scanDone,title:'Run your first scan',body:'Lakshya searches public job feeds for openings that match your roles.',label:busy?'Scanning…':'Find jobs now',action:onScan},
  ]
  const next=steps.findIndex(step=>!step.done)
  return <section className="jp-onboard" aria-label="Get started">
    <div className="jp-eyebrow">GET STARTED</div>
    <h2>Three steps to your first matches</h2>
    <p>Your dashboard fills in once Lakshya has something real to show.</p>
    <ol>{steps.map((step,i)=><li key={step.title} className={step.done?'done':i===next?'current':''}>
      <span className="jp-onboard-num" aria-hidden="true">{step.done?<Check size={17}/>:i+1}</span>
      <div><strong>{step.title}</strong><small>{step.done?'Done':step.body}</small></div>
      {!step.done && <button type="button" className={i===next?'jp-cta':'jp-outline-action'} disabled={busy&&i===2} onClick={step.action}>{step.label}{i===next && <ArrowRight size={16}/>}</button>}
    </li>)}</ol>
  </section>
}
function PageHeading({index,eyebrow,title,subtitle}:{index:string;eyebrow:string;title:string;subtitle:string}){
  // Signature treatment: the final word sits on a cobalt marker block with a lime full stop.
  const match=/^(.*?)(\S+?)([.!?]?)$/.exec(title.trim())
  const [lead,last,stop]=match?[match[1],match[2],match[3]]:['',title,'']
  return <div className="jp-page-heading"><div className="jp-eyebrow">{eyebrow} / {index}</div><h1>{lead}<span className="jp-marker">{last}<i>{stop||'.'}</i></span></h1><p>{subtitle}</p></div>
}
function EmptyState({icon:Icon,title,subtitle,action,onAction}:{icon:IconComponent;title:string;subtitle:string;action:string;onAction:()=>void}){
  return <div className="jp-empty"><div className="jp-empty-icon"><Icon size={39}/></div><span className="jp-eyebrow">NOTHING HERE YET</span><h2>{title}</h2><p>{subtitle}</p><button type="button" className="jp-cta" onClick={onAction}>{action}<ArrowUpRight size={17}/></button></div>
}
function JobCard({job,busy,tracked,onView,onBookmark}:{job:Job;busy:string|null;tracked:boolean;onView:()=>void;onBookmark:()=>void}){
  return <article className="jp-job-card"><div className="jp-job-company"><span className="jp-company-monogram">{job.company.slice(0,1).toUpperCase()}</span><div><strong>{job.company}</strong><small>{job.location || 'Location unspecified'}</small></div><button type="button" className="jp-bookmark" onClick={onBookmark} disabled={busy!==null} aria-label={job.saved?'Remove saved job':'Save job'}>{job.saved?<BookmarkCheck size={21}/>:<Bookmark size={21}/>}</button></div><h3>{job.title}</h3><p>{job.snippet||'Open listing for more information.'}</p><div className="jp-job-footer"><span>{job.source==='HIMALAYAS'?<a href="https://himalayas.app/jobs" target="_blank" rel="noopener noreferrer" title="Himalayas original jobs source">Himalayas ↗</a>:job.source.split(':')[0]} {tracked?'· In pipeline':''}</span><button type="button" onClick={onView}>View details <ArrowUpRight size={16}/></button></div></article>
}
/** optional: a feature that is fine to leave off (shown grey, not red, when it isn't set up). */
function HealthRow({name,value,good,optional=false}:{name:string;value:string;good:boolean;optional?:boolean}){
  return <div className="jp-health-row"><span className={'jp-health-dot '+(good?'on':optional?'idle':'off')}/><span>{name}</span><strong className={good?'good':optional?'idle':''}>{value}</strong></div>
}
function ActionStep({icon:Icon,title,body,action}:{icon:IconComponent;title:string;body:string;action:()=>void}){
  return <button type="button" className="jp-action-step" onClick={action}><span className="jp-step-icon"><Icon size={18}/></span><span><strong>{title}</strong><small>{body}</small></span><ArrowRight size={16}/></button>
}
function Field({name,value,onChange,placeholder,inputType='text',required=false}:{name:string;value:string;onChange:(value:string)=>void;placeholder:string;inputType?:string;required?:boolean}){
  return <label className="jp-field"><span>{name}</span><input type={inputType} value={value||''} required={required} onChange={e=>onChange(e.target.value)} placeholder={placeholder}/></label>
}
/** "AI (Groq)" for a hosted provider, "Local AI (Ollama)" otherwise. */
function aiName(ai: AIHealth | null): string {
  return ai?.provider && ai.provider !== 'Ollama' ? `AI (${ai.provider})` : 'Local AI (Ollama)'
}
/** Why AI analysis is (un)available, in words the owner can act on. */
function aiHint(ai: AIHealth | null): string {
  if (ai?.connected) return ai.provider && ai.provider !== 'Ollama' ? `Runs on ${ai.provider}. Your profile and the job description are sent to ${ai.provider} for each assessment.` : 'Runs through your configured Ollama endpoint.'
  if (ai?.problem) return 'AI is offline: ' + ai.problem
  if (!ai || ai.local) return 'Local AI is optional and not set up. Everything else in Lakshya works without it. To use AI match assessments, install Ollama (ollama.com) on the computer running Lakshya and run: ollama pull qwen2.5:1.5b. On a free cloud server, use a free hosted AI instead: set LAKSHYA_AI_BASE_URL to https://api.groq.com/openai/v1, LAKSHYA_AI_API_KEY to your Groq key and LAKSHYA_AI_MODEL to openai/gpt-oss-120b.'
  return `AI is offline: ${ai.provider || 'the configured AI endpoint'} is not reachable. Check LAKSHYA_AI_BASE_URL and LAKSHYA_AI_API_KEY.`
}
export default Workspace
