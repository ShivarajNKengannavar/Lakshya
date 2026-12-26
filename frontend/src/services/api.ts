export type Candidate = {
  id: number; name: string; email: string; phone: string; location: string
  skills: string; roles: string; locations: string; summary: string
  resumeFilename: string; resumeText: string
  /** ISO alpha-2 code for automatic discovery; '' = worldwide */
  discoveryCountry: string
  experienceLevel: 'ENTRY' | 'MID' | 'SENIOR' | 'ANY'
}
export type Source = {
  id: number; provider: string; slug: string; label: string; enabled: boolean
  lastSync: string | null; lastError: string | null
  /** Added by Lakshya from a discovered job; only jobs matching your target roles are imported from it. */
  autoAdded?: boolean
}
/** List row from GET /api/jobs: no full description, just a short snippet. */
export type Job = {
  id: number; source: string; title: string; company: string
  location: string; url: string; snippet: string; saved: boolean; createdAt: string
}
/** Full listing from GET /api/jobs/{id}. */
export type JobDetail = Omit<Job, 'snippet'> & { externalId: string; description: string; updatedAt: string }
export type Application = {
  id: number; jobId: number; status: string; notes: string; evidence: string; updatedAt: string
}
export type Stats = { discovered: number; saved: number; applications: number; approvals: number; interviews: number }
export type AIHealth = { connected: boolean; model: string; local: boolean; provider?: string; problem?: string | null }
/** A recruiter from the owner's own list (private: only the signed-in owner can read these). */
export type ContactView = { id: number; fullName: string; firstName: string | null; title: string | null; email: string | null; linkedinUrl: string | null; city: string | null; company: string; contactedAt: string | null }
export type ContactSummary = { contacts: number; contacted: number; companies: number; checked: number; boardsFound: number; checking: boolean; progress: number; total: number; lastCheck: string | null }
export type ContactImport = { rows: number; added: number; duplicates: number; skipped: number; companies: number; newCompanies: number }
export type OutreachDraft = { subject: string; body: string; aiGenerated: boolean }
export type Assessment = { jobTitle: string; company: string; model: string; result: string; aiGenerated: boolean }
export type SyncReport = { sourceId: number; received: number; saved: number; error: string | null }
export type SystemHealth = { backend: string; database: string }
/** Autopilot approval item: an auto-shortlisted (or approved) application with its job. */
export type Approval = {
  id: number; status: 'READY_FOR_REVIEW' | 'APPROVED'; origin: 'AUTO' | 'MANUAL'; matchReasons: string
  createdAt: string; updatedAt: string; job: Job | null
  /** Auto-apply progress: null (queued), FILLING, REVIEW, NEEDS_YOU, FAILED, SUBMITTED */
  applyState: string | null; applyNote: string | null; applyAttempts: number; autoApplySupported: boolean
  /** The résumé auto-apply will send: the owner's choice, or the best match (auto = true). */
  resume: { id: number; label: string; auto: boolean } | null
}
/** A résumé: the main one (id 0) or a named version. */
export type ResumeItem = { id: number; label: string; filename: string; main: boolean; uploadedAt: string }
export type AutoApplyMode = 'OFF' | 'PRACTICE' | 'AUTO_SUBMIT'
/** Auto-apply work queue, for the live dashboard (GET /autoapply/queue). */
export type QueueState = 'READY' | 'RUNNING' | 'DONE' | 'DEAD' | 'CANCELLED'
export type QueueStats = { byState: Record<QueueState, number>; dueNow: number; scheduled: number; oldestDueSeconds: number | null; doneLastHour: number; failedLastHour: number; avgSeconds: number | null }
export type QueueRow = { id: number; applicationId: number; state: QueueState; attempts: number; maxAttempts: number; runAfter: string; worker: string | null; leaseUntil: string | null; lastError: string | null; createdAt: string; startedAt: string | null; finishedAt: string | null; title: string | null; company: string | null; applyState: string | null }
export type QueueWorker = { name: string; lastSeen: string; waiting: boolean; fillingApplicationId: number | null }
export type QueueView = { mode: AutoApplyMode; stats: QueueStats; recent: QueueRow[]; workers: QueueWorker[] }
export type AppNotification = { id: number; type: string; title: string; body: string | null; link: string | null; createdAt: string; readAt: string | null }
export type NotificationFeed = { items: AppNotification[]; unread: number }
export type ScanResult = { checked: number; shortlisted: number; message: string }

const KEY = 'lakshya-access-key'
export function getAccessKey(): string {
  try { return sessionStorage.getItem(KEY) || '' } catch { return '' }
}
export function setAccessKey(key: string): void {
  try {
    if (key.trim()) sessionStorage.setItem(KEY, key.trim())
    else sessionStorage.removeItem(KEY)
  } catch { /* Private browsing / disabled storage */ }
}
export class AuthError extends Error {
  constructor(message: string) { super(message); this.name = 'AuthError' }
}
const base = (import.meta.env.VITE_API_BASE_URL || '').replace(/\/$/, '')
export async function api<T>(path: string, options: RequestInit = {}): Promise<T> {
  const key = getAccessKey()
  if (!key) throw new AuthError('Enter your Lakshya access key to unlock the workspace.')
  const headers = new Headers(options.headers)
  headers.set('Authorization', 'Bearer ' + key)
  if (!(options.body instanceof FormData)) headers.set('Content-Type', 'application/json')
  const response = await fetch(base + '/api' + path, {
    ...options, headers, cache: 'no-store',
  })
  if (!response.ok) {
    const fallback = 'Request failed (' + response.status + ')'
    let detail = fallback
    try {
      const problem = await response.json() as { detail?: string; message?: string; error?: string }
      detail = problem.detail || problem.message || problem.error || fallback
    } catch { /* Non-JSON errors */ }
    if (response.status === 401 || response.status === 403) throw new AuthError(detail)
    throw new Error(detail)
  }
  if (response.status === 204) return undefined as T
  return response.json() as Promise<T>
}
export const json = (value: unknown): RequestInit => ({ method: 'POST', body: JSON.stringify(value) })
export const put = (value: unknown): RequestInit => ({ method: 'PUT', body: JSON.stringify(value) })
