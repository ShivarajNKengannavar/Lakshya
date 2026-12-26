import { useCallback, useEffect, useState } from 'react'
import { Activity, Clock3, FastForward, RotateCcw, Skull, Timer, Zap } from 'lucide-react'
import { api } from '../services/api'
import type { QueueRow, QueueState, QueueView } from '../services/api'
import { timeAgo } from './time'

/**
 * Live view of the auto-apply work queue: what is being filled right now, what waits, what will be retried, what gave
 * up (dead-lettered), and which workers are connected. Refreshes every few seconds while visible; pauses when the tab is
 * hidden, so an idle tab does not keep the free database awake.
 */
const FILTERS: { key: 'ALL' | QueueState; label: string }[] = [
  { key: 'ALL', label: 'All' }, { key: 'RUNNING', label: 'Filling' }, { key: 'READY', label: 'Waiting' },
  { key: 'DONE', label: 'Done' }, { key: 'DEAD', label: 'Gave up' }, { key: 'CANCELLED', label: 'Cancelled' },
]
const REFRESH_MS = 4000

function stateLabel(r: QueueRow, now: number): { text: string; tone: string } {
  switch (r.state) {
    case 'RUNNING': return { text: 'Filling', tone: 'live' }
    case 'READY': return new Date(r.runAfter).getTime() > now ? { text: 'Retrying ' + inTime(r.runAfter, now), tone: 'warn' } : { text: 'Waiting', tone: 'idle' }
    case 'DONE': return { text: doneText(r.applyState), tone: 'ok' }
    case 'DEAD': return { text: 'Gave up', tone: 'bad' }
    default: return { text: 'Cancelled', tone: 'idle' }
  }
}
function doneText(applyState: string | null): string {
  if (applyState === 'SUBMITTED') return 'Applied'
  if (applyState === 'REVIEW') return 'Filled · check it'
  if (applyState === 'NEEDS_YOU') return 'Needs you'
  return 'Done'
}
function inTime(iso: string, now: number): string {
  const s = Math.max(0, Math.round((new Date(iso).getTime() - now) / 1000))
  return s < 60 ? `in ${s}s` : `in ${Math.round(s / 60)}m`
}
function duration(seconds: number | null): string {
  if (seconds === null) return '—'
  if (seconds < 60) return Math.round(seconds) + 's'
  const m = Math.floor(seconds / 60), s = Math.round(seconds % 60)
  return m < 60 ? `${m}m ${s}s` : `${Math.floor(m / 60)}h ${m % 60}m`
}

export default function QueueDashboard() {
  const [view, setView] = useState<QueueView | null>(null)
  const [filter, setFilter] = useState<'ALL' | QueueState>('ALL')
  const [error, setError] = useState<string | null>(null)
  const [acting, setActing] = useState<number | null>(null)
  const [now, setNow] = useState(() => Date.now())   // the clock for "in 42s" countdowns, ticking between refreshes

  const load = useCallback(async () => {
    try {
      setView(await api<QueueView>('/autoapply/queue' + (filter === 'ALL' ? '' : '?state=' + filter)))
      setError(null)
    } catch (e) { setError(e instanceof Error ? e.message : 'Could not load the queue') }
  }, [filter])

  useEffect(() => {
    let timer: number | undefined
    const run = () => { if (document.visibilityState === 'visible') void load() }
    const start = () => { window.clearInterval(timer); timer = window.setInterval(run, REFRESH_MS) }
    const first = window.setTimeout(run, 0)
    start()
    const onVisible = () => { if (document.visibilityState === 'visible') run() }
    document.addEventListener('visibilitychange', onVisible)
    const ticker = window.setInterval(() => setNow(Date.now()), 1000)
    return () => { window.clearTimeout(first); window.clearInterval(timer); window.clearInterval(ticker); document.removeEventListener('visibilitychange', onVisible) }
  }, [load])

  async function act(id: number, path: string) {
    setActing(id)
    try { await api<unknown>(path, { method: 'POST' }); await load() }
    catch (e) { setError(e instanceof Error ? e.message : 'That did not work') }
    finally { setActing(null) }
  }

  const s = view?.stats
  const tiles = s ? [
    { icon: Zap, label: 'Filling now', value: s.byState.RUNNING, tone: s.byState.RUNNING ? 'live' : '' },
    { icon: Clock3, label: 'Waiting', value: s.dueNow, tone: '' },
    { icon: RotateCcw, label: 'Retrying later', value: s.scheduled, tone: s.scheduled ? 'warn' : '' },
    { icon: Activity, label: 'Done in the last hour', value: s.doneLastHour, tone: '' },
    { icon: Skull, label: 'Gave up', value: s.byState.DEAD, tone: s.byState.DEAD ? 'bad' : '' },
  ] : []
  const live = (view?.workers ?? []).filter(w => w.waiting || w.fillingApplicationId !== null)

  return (
    <section className="jp-panel jp-queue" aria-label="Auto-apply queue">
      <div className="jp-queue-head">
        <div>
          <div className="jp-eyebrow">AUTO-APPLY QUEUE <span className="jp-queue-live" aria-hidden="true"/> LIVE</div>
          <h3>What Lakshya is applying to.</h3>
        </div>
        {view && <span className={'jp-queue-mode ' + view.mode.toLowerCase()}>{view.mode === 'OFF' ? 'Auto-apply is off' : view.mode === 'PRACTICE' ? 'Practice: fills, never submits' : 'Auto-submit'}</span>}
      </div>

      {error && <p className="jp-contacts-error" role="alert">{error}</p>}
      {!view && !error && <p className="jp-queue-empty">Loading the queue…</p>}

      {view && <>
        <div className="jp-queue-tiles">
          {tiles.map(t => (
            <div key={t.label} className={'jp-queue-tile ' + t.tone}>
              <t.icon size={15} aria-hidden="true"/>
              <strong>{t.value}</strong>
              <span>{t.label}</span>
            </div>
          ))}
        </div>
        <div className="jp-queue-facts">
          <span><Timer size={13} aria-hidden="true"/> Average fill <strong>{duration(view.stats.avgSeconds)}</strong></span>
          <span><Clock3 size={13} aria-hidden="true"/> Oldest waiting <strong>{view.stats.oldestDueSeconds === null ? '—' : duration(view.stats.oldestDueSeconds)}</strong></span>
          <span>Workers connected <strong>{live.length}</strong></span>
        </div>

        <div className="jp-queue-workers">
          {view.workers.length === 0
            ? <p className="jp-queue-empty">No worker has connected yet. The cloud worker runs every 2 hours; run <code>npm run watch</code> on a computer to apply within seconds.</p>
            : view.workers.map(w => (
              <div key={w.name} className={'jp-worker' + (w.fillingApplicationId !== null ? ' filling' : w.waiting ? ' waiting' : '')}>
                <span className="jp-worker-dot" aria-hidden="true"/>
                <strong>{w.name}</strong>
                <small>{w.fillingApplicationId !== null ? 'filling an application' : w.waiting ? 'waiting for work' : 'seen ' + timeAgo(w.lastSeen, now)}</small>
              </div>
            ))}
        </div>

        <div className="jp-queue-filters" role="tablist" aria-label="Show">
          {FILTERS.map(f => (
            <button key={f.key} type="button" role="tab" aria-selected={filter === f.key} className={filter === f.key ? 'on' : ''} onClick={() => setFilter(f.key)}>{f.label}</button>
          ))}
        </div>

        {view.recent.length === 0
          ? <p className="jp-queue-empty">{filter === 'ALL' ? 'Nothing queued yet. Approve a job on Greenhouse, Lever, Ashby, Workable or Recruitee and it appears here.' : 'Nothing here right now.'}</p>
          : <ul className="jp-queue-list">
            {view.recent.map(r => {
              const st = stateLabel(r, now)
              return (
                <li key={r.id}>
                  <div className="jp-queue-job">
                    <strong>{r.title || 'Application #' + r.applicationId}</strong>
                    <small>{[r.company, r.worker && r.state === 'RUNNING' ? 'by ' + r.worker : null, 'attempt ' + Math.max(r.attempts, 1) + ' of ' + r.maxAttempts].filter(Boolean).join(' · ')}</small>
                    {r.lastError && (r.state === 'DEAD' || r.state === 'READY') && <small className="jp-queue-error">{r.lastError}</small>}
                  </div>
                  <div className="jp-queue-side">
                    <span className={'jp-queue-state ' + st.tone}>{st.text}</span>
                    <small>{timeAgo(r.finishedAt || r.startedAt || r.createdAt, now)}</small>
                    {r.state === 'DEAD' && <button type="button" className="jp-outline-action" disabled={acting === r.id} onClick={() => void act(r.id, `/autoapply/${r.applicationId}/retry`)}><RotateCcw size={13}/> Retry</button>}
                    {r.state === 'READY' && new Date(r.runAfter).getTime() > now && <button type="button" className="jp-outline-action" disabled={acting === r.id} onClick={() => void act(r.id, `/autoapply/queue/${r.id}/run-now`)}><FastForward size={13}/> Run now</button>}
                  </div>
                </li>
              )
            })}
          </ul>}
      </>}
    </section>
  )
}
