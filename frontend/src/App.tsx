import { useEffect, useState } from 'react'
import { AnimatePresence, motion, useReducedMotion } from 'framer-motion'
import {
  Activity, ArrowDownRight, ArrowRight, ArrowUpRight, Bell, Bookmark,
  BriefcaseBusiness, Check, ChevronDown, CircleHelp, Command, Compass,
  Github, LayoutDashboard, Menu, Moon, Radar, Search, Settings2,
  ShieldCheck, Sparkles, Sun, X, Zap,
} from 'lucide-react'
import { useSystemStatus } from './hooks/useSystemStatus'
import './App.css'

type Page = 'Overview' | 'Discover' | 'Saved jobs' | 'Applications' | 'AI Pilot' | 'Settings'
type Theme = 'dark' | 'light'

const nav: { label: Page; icon: typeof LayoutDashboard }[] = [
  { label: 'Overview', icon: LayoutDashboard },
  { label: 'Discover', icon: Compass },
  { label: 'Saved jobs', icon: Bookmark },
  { label: 'Applications', icon: BriefcaseBusiness },
  { label: 'AI Pilot', icon: Sparkles },
  { label: 'Settings', icon: Settings2 },
]

const pageDetails: Record<Page, { eyebrow: string; headline: string; subheading: string }> = {
  Overview: { eyebrow: 'WORKSPACE / 001', headline: 'Your next move.', subheading: 'A clearer view of what is working and what comes next.' },
  Discover: { eyebrow: 'EXPLORE / 002', headline: 'Find your opening.', subheading: 'Your job discovery engine will appear here once connected.' },
  'Saved jobs': { eyebrow: 'SHORTLIST / 003', headline: 'Worth a closer look.', subheading: 'Keep promising opportunities within reach.' },
  Applications: { eyebrow: 'TRACK / 004', headline: 'Every move matters.', subheading: 'A transparent history of submitted applications.' },
  'AI Pilot': { eyebrow: 'INTELLIGENCE / 005', headline: 'Smarter, not louder.', subheading: 'Local AI is planned for honest, profile-grounded matching.' },
  Settings: { eyebrow: 'PREFERENCES / 006', headline: 'Make it yours.', subheading: 'Control how JobPilot looks and behaves on your device.' },
}

function readTheme(): Theme {
  try {
    return window.localStorage.getItem('jobpilot-theme') === 'light' ? 'light' : 'dark'
  } catch {
    return 'dark'
  }
}

function App() {
  const [theme, setTheme] = useState<Theme>(readTheme)
  const [page, setPage] = useState<Page>('Overview')
  const [mobileMenu, setMobileMenu] = useState(false)
  const [showNotifications, setShowNotifications] = useState(false)
  const [search, setSearch] = useState('')
  const [searchOpen, setSearchOpen] = useState(false)
  const reduceMotion = useReducedMotion()
  const status = useSystemStatus()

  useEffect(() => {
    document.documentElement.dataset.theme = theme
    document.documentElement.style.colorScheme = theme
    try { window.localStorage.setItem('jobpilot-theme', theme) } catch { /* storage disabled */ }
  }, [theme])

  useEffect(() => {
    const onKeys = (event: KeyboardEvent) => {
      if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'k') {
        event.preventDefault()
        setSearchOpen(true)
      }
      if (event.key === 'Escape') {
        setSearchOpen(false)
        setShowNotifications(false)
        setMobileMenu(false)
      }
    }
    window.addEventListener('keydown', onKeys)
    return () => window.removeEventListener('keydown', onKeys)
  }, [])

  const navigate = (next: Page) => {
    setPage(next)
    setMobileMenu(false)
    setSearchOpen(false)
    setSearch('')
  }

  const headline = pageDetails[page]
  const online = status.backend === 'online'
  const filteredPages = nav.filter(item => item.label.toLowerCase().includes(search.toLowerCase()))

  return (
    <div className="app-shell">
      <div className="ambient ambient-one" aria-hidden="true" />
      <div className="ambient ambient-two" aria-hidden="true" />
      {mobileMenu && <button type="button" className="sidebar-scrim" onClick={() => setMobileMenu(false)} aria-label="Close menu" />}
      <aside className={'sidebar glass ' + (mobileMenu ? 'sidebar-open' : '')}>
        <div className="brand" onClick={() => navigate('Overview')} role="button" tabIndex={0} onKeyDown={e => { if (e.key === 'Enter') navigate('Overview') }}>
          <span className="brand-icon"><Zap size={22} strokeWidth={2.7} fill="currentColor" /></span>
          <span className="brand-word">jobpilot<span className="brand-dot">.</span></span>
          <span className="brand-version">BETA</span>
        </div>
        <div className="sidebar-label">YOUR SPACE</div>
        <nav className="side-nav" aria-label="Main navigation">
          {nav.map(item => {
            const Icon = item.icon
            return (
              <button type="button" key={item.label} className={'nav-link ' + (page === item.label ? 'active' : '')} onClick={() => navigate(item.label)} aria-current={page === item.label ? 'page' : undefined}>
                {page === item.label && <motion.span layoutId="active-nav" className="nav-highlight" transition={{ type: 'spring', stiffness: 350, damping: 34 }} />}
                <Icon size={19} strokeWidth={1.8} />
                <span>{item.label}</span>
                {page === item.label && <span className="nav-trace" />}
              </button>
            )
          })}
        </nav>
        <div className="sidebar-bottom">
          <div className="sidebar-tip">
            <div className="tip-symbol"><Sparkles size={19} /></div>
            <span className="tip-title">Build your momentum.</span>
            <p>Smarter job discovery is coming to this workspace.</p>
            <button type="button" onClick={() => navigate('AI Pilot')}>Explore AI Pilot <ArrowUpRight size={15} /></button>
          </div>
          <a className="repo-link" href="https://github.com/ShivarajNKengannavar/JobPilot-AI" target="_blank" rel="noreferrer"><Github size={16} /> Project repository <ArrowUpRight size={14}/></a>
          <div className="profile">
            <div className="avatar">S</div>
            <span><strong>Shivaraj</strong><small>Local workspace</small></span>
            <ChevronDown size={16} className="muted-icon" />
          </div>
        </div>
      </aside>

      <div className="content-area">
        <header className="topbar">
          <div className="topbar-left">
            <button type="button" className="icon-button mobile-toggle" onClick={() => setMobileMenu(true)} aria-label="Open navigation"><Menu size={21} /></button>
            <div className="breadcrumb">Workspace <span>/</span> <b>{page}</b></div>
          </div>
          <div className="topbar-actions">
            <div className={'system-pill ' + (online ? 'is-online' : 'is-offline')} title="Spring Boot health endpoint">
              <span className="status-dot" /> {status.loading ? 'Checking backend' : online ? 'Backend online' : 'Backend offline'}
            </div>
            <button type="button" className="quick-search" onClick={() => setSearchOpen(true)}><Search size={17} /><span>Quick jump</span><kbd>⌘ K</kbd></button>
            <button type="button" className="icon-button" onClick={() => setTheme(v => v === 'dark' ? 'light' : 'dark')} aria-label={theme === 'dark' ? 'Switch to light mode' : 'Switch to dark mode'} title="Toggle theme">
              {theme === 'dark' ? <Sun size={20} /> : <Moon size={20} />}
            </button>
            <div className="notifications-wrap">
              <button type="button" className="icon-button" onClick={() => setShowNotifications(v => !v)} aria-label="Notifications" aria-expanded={showNotifications}><Bell size={19} /></button>
              {showNotifications && <div className="notification-popover glass"><strong>Notifications</strong><p>Nothing new yet. Important activity will appear here when notifications are implemented.</p></div>}
            </div>
          </div>
        </header>

        <main className="main-content">
          <AnimatePresence mode="wait">
            <motion.div key={page} initial={reduceMotion ? false : { opacity: 0, y: 12 }} animate={{ opacity: 1, y: 0 }} exit={reduceMotion ? {} : { opacity: 0, y: -8 }} transition={{ duration: reduceMotion ? 0 : .26 }}>
              {page === 'Overview' ? (
                <>
                  <div className="section-intro">
                    <div><span className="eyebrow"><span className="eyebrow-line"/> {headline.eyebrow}</span><h1>Good evening, <span className="outline-text">Shivaraj.</span></h1><p>{headline.subheading}</p></div>
                    <span className="edition">01 / CAREER COMMAND CENTRE</span>
                  </div>
                  <section className="hero-panel">
                    <div className="hero-copy">
                      <div className="hero-eyebrow"><span className="live-marker" /> YOUR NEXT CHAPTER STARTS HERE</div>
                      <h2>Make your<br/><span>next move.</span></h2>
                      <p>Discover opportunities. Track the details.<br/>Move forward with intention.</p>
                      <button type="button" className="lime-button" onClick={() => navigate('Discover')}>Explore opportunities <ArrowUpRight size={18}/></button>
                    </div>
                    <div className="hero-art" aria-hidden="true"><div className="orb-core"/><div className="orb-ring ring-one"/><div className="orb-ring ring-two"/><div className="orb-ring ring-three"/><div className="orb-ring ring-four"/><span className="orb-caption">THE FUTURE IS IN MOTION ↗</span></div>
                    <span className="hero-index">JP — 001 / 2026</span>
                  </section>

                  <div className="section-heading"><div><span className="eyebrow">THE NUMBERS</span><h3>Career snapshot<span className="accent-period">.</span></h3></div><span className="quiet-note">Real data only · No placeholder achievements</span></div>
                  <div className="stat-grid">
                    <StatCard icon={Radar} label="Discovered jobs" value="0" note="Engine not connected" featured />
                    <StatCard icon={ArrowUpRight} label="Applications sent" value="0" note="No submissions recorded" />
                    <StatCard icon={ShieldCheck} label="Awaiting approval" value="0" note="No pending reviews" />
                    <StatCard icon={BriefcaseBusiness} label="Interviews" value="0" note="No interviews recorded" />
                  </div>

                  <div className="bottom-grid">
                    <section className="surface-panel activity-panel">
                      <div className="panel-heading"><div><span className="eyebrow">THE PROCESS</span><h3>Application activity</h3></div><span className="mini-tag">LAST 7 DAYS</span></div>
                      <div className="empty-chart" aria-label="No applications available to chart">
                        <div className="chart-lines" aria-hidden="true"><span/><span/><span/><span/></div>
                        <div className="empty-chart-content"><span className="empty-icon"><Activity size={22}/></span><strong>Nothing on the board. Yet.</strong><small>Once applications are tracked, your activity will appear here.</small></div>
                        <div className="chart-labels"><span>M</span><span>T</span><span>W</span><span>T</span><span>F</span><span>S</span><span>S</span></div>
                      </div>
                    </section>
                    <section className="surface-panel system-panel">
                      <div className="panel-heading"><div><span className="eyebrow">UNDER THE HOOD</span><h3>System pulse</h3></div><span className="pulse-graphic"><Activity size={21}/></span></div>
                      <div className="system-items">
                        <SystemRow name="Spring Boot API" note="Live health probe" state={status.backend} />
                        <SystemRow name="PostgreSQL" note="Database health via Spring Boot" state={status.database} />
                        <SystemRow name="Local AI / Ollama" note="Status integration pending" state="unconfigured" />
                      </div>
                      <div className="system-footer"><CircleHelp size={16}/><span>Last checked: {status.checkedAt || 'Not yet checked'}</span><button type="button" onClick={status.refresh} disabled={status.loading}>Refresh <ArrowRight size={14}/></button></div>
                    </section>
                  </div>
                  <div className="footer-note"><span>BUILT TO GO FURTHER.</span><span>JOBPILOT / PRIVATE BETA</span></div>
                </>
              ) : (
                <>
                  <div className="section-intro interior-heading"><div><span className="eyebrow"><span className="eyebrow-line"/> {headline.eyebrow}</span><h1>{headline.headline}</h1><p>{headline.subheading}</p></div></div>
                  {page === 'Settings' ? (
                    <div className="interior-grid">
                      <section className="surface-panel settings-card"><span className="eyebrow">APPEARANCE</span><h3>Choose your atmosphere.</h3><p>Your choice is remembered on this browser.</p><div className="theme-options"><button type="button" className={'theme-option ' + (theme === 'dark' ? 'selected' : '')} onClick={() => setTheme('dark')}><Moon size={21}/> Ink mode {theme === 'dark' && <Check size={17}/>}</button><button type="button" className={'theme-option ' + (theme === 'light' ? 'selected' : '')} onClick={() => setTheme('light')}><Sun size={21}/> Daylight mode {theme === 'light' && <Check size={17}/>}</button></div></section>
                      <section className="surface-panel settings-card"><span className="eyebrow">SYSTEM</span><h3>Connection status.</h3><SystemRow name="Spring Boot" note="Local API" state={status.backend}/><button type="button" className="text-action" onClick={status.refresh}>Check connection <ArrowRight size={16}/></button></section>
                    </div>
                  ) : (
                    <section className="interior-blank surface-panel">
                      <div className="blank-illustration"><span className="blank-ring"/><Zap size={46}/></div>
                      <span className="eyebrow">FOUNDATION READY / FEATURE UPCOMING</span>
                      <h2>{page === 'Discover' ? 'Great things take connection.' : page === 'Applications' ? 'Your story starts with one application.' : page === 'Saved jobs' ? 'Keep your options open.' : 'Intelligence, with integrity.'}</h2>
                      <p>{page === 'Discover' ? 'No live job provider is connected yet. We will only show verified job data when discovery is implemented.' : page === 'Applications' ? 'No submissions have been recorded. We will never claim an application was sent without confirmation.' : page === 'Saved jobs' ? 'Saved opportunities will appear here once job discovery is connected.' : 'The local AI matching workflow is not yet enabled. No invented scores or automated submissions.'}</p>
                      <button type="button" className="lime-button" onClick={() => navigate('Overview')}>Back to overview <ArrowUpRight size={18}/></button>
                    </section>
                  )}
                </>
              )}
            </motion.div>
          </AnimatePresence>
        </main>
      </div>

      <AnimatePresence>
        {searchOpen && <motion.div className="search-overlay" initial={{opacity:0}} animate={{opacity:1}} exit={{opacity:0}} onMouseDown={() => setSearchOpen(false)}>
          <motion.div className="search-dialog glass" initial={reduceMotion?false:{opacity:0,y:-15,scale:.98}} animate={{opacity:1,y:0,scale:1}} exit={{opacity:0,y:-10}} onMouseDown={e => e.stopPropagation()} role="dialog" aria-modal="true" aria-label="Quick navigation">
            <div className="search-input-row"><Search size={21}/><input autoFocus placeholder="Jump to a page..." value={search} onChange={e=>setSearch(e.target.value)}/><button type="button" onClick={()=>setSearchOpen(false)} aria-label="Close search"><X size={18}/></button></div>
            <div className="search-results">{filteredPages.length ? filteredPages.map(item=>{const Icon=item.icon;return <button type="button" key={item.label} onClick={()=>navigate(item.label)}><Icon size={18}/>{item.label}<ArrowUpRight size={15}/></button>}) : <p>No matching pages.</p>}</div>
            <div className="search-hint"><Command size={14}/> QUICK NAVIGATION <span>ESC TO CLOSE</span></div>
          </motion.div>
        </motion.div>}
      </AnimatePresence>
    </div>
  )
}

function StatCard({ icon: Icon, label, value, note, featured = false }: { icon: typeof Radar; label: string; value: string; note: string; featured?: boolean }) {
  return <motion.article whileHover={{ y: -4 }} transition={{ duration: .2 }} className={'stat-card ' + (featured ? 'stat-featured' : '')}>
    <div className="stat-top"><span className="stat-icon"><Icon size={22} strokeWidth={1.8}/></span><ArrowUpRight size={17} className="stat-arrow"/></div>
    <strong className="stat-number">{value}<span className="stat-decimal">.</span></strong>
    <h4>{label}</h4><span className="stat-note">{featured?<ArrowDownRight size={14}/>:<span className="small-dot"/>}{note}</span>
  </motion.article>
}

function SystemRow({name,note,state}:{name:string;note:string;state:'online'|'offline'|'unconfigured'|'unknown'}) {
  return <div className="system-row"><span className={'system-row-dot '+state}/><span className="system-row-text"><strong>{name}</strong><small>{note}</small></span><span className={'system-state '+state}>{state === 'online' ? 'Connected' : state === 'offline' ? 'Offline' : state === 'unknown' ? 'Unknown' : 'Not configured'}</span></div>
}

export default App
