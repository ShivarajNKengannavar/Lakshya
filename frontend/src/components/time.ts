/** Short relative time, e.g. "just now", "5m ago", "3h ago", "2d ago"; falls back to a date. */
export function timeAgo(value: string | null | undefined, now: number = Date.now()): string {
  if (!value) return ''
  const time = new Date(value).getTime()
  if (Number.isNaN(time)) return ''
  const seconds = Math.max(0, Math.round((now - time) / 1000))
  if (seconds < 45) return 'just now'
  const minutes = Math.round(seconds / 60)
  if (minutes < 60) return minutes + 'm ago'
  const hours = Math.round(minutes / 60)
  if (hours < 24) return hours + 'h ago'
  const days = Math.round(hours / 24)
  if (days < 7) return days + 'd ago'
  return new Date(value).toLocaleDateString()
}
