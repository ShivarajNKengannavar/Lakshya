import { useEffect, useRef, useState } from 'react'
import { ArrowRight, Bell, BellRing, Inbox } from 'lucide-react'
import type { AppNotification, NotificationFeed } from '../services/api'
import { timeAgo } from './time'
import './autopilot.css'

type Props = {
  feed: NotificationFeed | null
  /** Marks everything read on the server (called when the panel opens with unread items). */
  onMarkRead: () => void
  /** Opens the workspace page a notification points to. */
  onSelect: (link: string) => void
}

/** Top-bar bell: unread badge plus a dropdown of the latest notifications. */
export default function NotificationBell({ feed, onMarkRead, onSelect }: Props) {
  const [open, setOpen] = useState(false)
  // Items that were unread when the panel opened stay highlighted while it is open.
  const [fresh, setFresh] = useState<Set<number>>(new Set())
  const root = useRef<HTMLDivElement>(null)
  const unread = feed?.unread ?? 0
  const items = feed?.items ?? []

  useEffect(() => {
    if (!open) return
    const outside = (event: MouseEvent) => { if (root.current && !root.current.contains(event.target as Node)) setOpen(false) }
    const escape = (event: KeyboardEvent) => { if (event.key === 'Escape') setOpen(false) }
    document.addEventListener('mousedown', outside)
    document.addEventListener('keydown', escape)
    return () => { document.removeEventListener('mousedown', outside); document.removeEventListener('keydown', escape) }
  }, [open])

  const toggle = () => {
    if (!open) {
      setFresh(new Set(items.filter(n => !n.readAt).map(n => n.id)))
      if (unread > 0) onMarkRead()
    }
    setOpen(!open)
  }
  const select = (n: AppNotification) => { setOpen(false); if (n.link) onSelect(n.link) }

  return <div className="jp-bell" ref={root}>
    <button type="button" className={'jp-icon jp-bell-button' + (unread > 0 ? ' has-unread' : '')} onClick={toggle}
      aria-haspopup="dialog" aria-expanded={open}
      aria-label={unread > 0 ? `Notifications, ${unread} unread` : 'Notifications'} title="Notifications">
      {unread > 0 ? <BellRing size={19} /> : <Bell size={19} />}
      {unread > 0 && <span className="jp-bell-badge" aria-hidden="true">{unread > 9 ? '9+' : unread}</span>}
    </button>
    {open && <div className="jp-bell-panel" role="dialog" aria-label="Notifications">
      <div className="jp-bell-head">
        <strong>Notifications</strong>
        <span>{fresh.size > 0 ? fresh.size + ' new' : 'All caught up'}</span>
      </div>
      {items.length === 0
        ? <div className="jp-bell-empty"><Inbox size={26} /><strong>You're all caught up.</strong><span>New matches waiting for approval will appear here.</span></div>
        : <ul className="jp-bell-list">
            {items.map(n => <li key={n.id}>
              <button type="button" className={fresh.has(n.id) ? 'fresh' : ''} onClick={() => select(n)} disabled={!n.link}>
                <span className="jp-bell-icon"><Inbox size={16} /></span>
                <span className="jp-bell-text"><strong>{n.title}</strong>{n.body && <small>{n.body}</small>}<time dateTime={n.createdAt}>{timeAgo(n.createdAt)}</time></span>
              </button>
            </li>)}
          </ul>}
      <button type="button" className="jp-bell-foot" onClick={() => { setOpen(false); onSelect('Approvals') }}>
        Open approvals inbox <ArrowRight size={15} />
      </button>
    </div>}
  </div>
}
