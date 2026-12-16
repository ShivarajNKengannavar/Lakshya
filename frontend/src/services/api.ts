export type Candidate = {
  id: number; name: string; email: string; phone: string; location: string
  skills: string; roles: string; locations: string; summary: string
  resumeFilename: string; resumeText: string
}
export type Source = {
  id: number; provider: string; slug: string; label: string; enabled: boolean
  lastSync: string | null; lastError: string | null
}
export type Job = {
  id: number; source: string; externalId: string; title: string; company: string
  location: string; url: string; description: string; saved: boolean
  createdAt: string; updatedAt: string
}
export type Application = {
  id: number; jobId: number; status: string; notes: string; evidence: string; updatedAt: string
}
export type Stats = {
  discovered: number; saved: number; applications: number; approvals: number; interviews: number
}
export type AIHealth = { connected: boolean; model: string }
export type Assessment = { jobTitle: string; company: string; model: string; result: string; aiGenerated: boolean }
export type SyncReport = { sourceId: number; received: number; saved: number; error: string | null }
export type SystemHealth = { backend: string; database: string }

export async function api<T>(path: string, options: RequestInit = {}): Promise<T> {
  const response = await fetch('/api' + path, {
    ...options,
    headers: options.body instanceof FormData ? options.headers : {
      'Content-Type': 'application/json',
      ...options.headers,
    },
    cache: 'no-store',
  })
  if (!response.ok) {
    const fallback = 'Request failed (' + response.status + ')'
    try {
      const problem = await response.json() as { detail?: string; message?: string; error?: string }
      throw new Error(problem.detail || problem.message || problem.error || fallback)
    } catch (error) {
      if (error instanceof SyntaxError) throw new Error(fallback)
      throw error
    }
  }
  if (response.status === 204) return undefined as T
  return response.json() as Promise<T>
}
export const json = (value: unknown): RequestInit => ({ method: 'POST', body: JSON.stringify(value) })
export const put = (value: unknown): RequestInit => ({ method: 'PUT', body: JSON.stringify(value) })
