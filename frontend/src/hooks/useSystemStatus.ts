import { useCallback, useEffect, useState } from 'react'

type Connection = 'online' | 'offline' | 'unknown'
type SystemStatus = {
  backend: Connection
  database: Connection
  loading: boolean
  checkedAt: string | null
  refresh: () => Promise<void>
}

export function useSystemStatus(): SystemStatus {
  const [backend, setBackend] = useState<Connection>('unknown')
  const [database, setDatabase] = useState<Connection>('unknown')
  const [loading, setLoading] = useState(true)
  const [checkedAt, setCheckedAt] = useState<string | null>(null)

  const refresh = useCallback(async () => {
    setLoading(true)
    const controller = new AbortController()
    const timeout = window.setTimeout(() => controller.abort(), 5000)
    try {
      const response = await fetch('/api/system/status', { signal: controller.signal, cache: 'no-store' })
      if (!response.ok) throw new Error('Backend status probe failed')
      const data: unknown = await response.json()
      if (!data || typeof data !== 'object') throw new Error('Invalid status response')
      const status = data as { backend?: string; database?: string }
      setBackend(status.backend === 'UP' ? 'online' : 'offline')
      setDatabase(status.database === 'UP' ? 'online' : status.database === 'DOWN' ? 'offline' : 'unknown')
    } catch {
      setBackend('offline')
      setDatabase('unknown')
    } finally {
      window.clearTimeout(timeout)
      setCheckedAt(new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }))
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    // Schedule the initial request outside the effect body to keep React effect state updates predictable.
    const initial = window.setTimeout(() => { void refresh() }, 0)
    const interval = window.setInterval(() => { void refresh() }, 30000)
    return () => {
      window.clearTimeout(initial)
      window.clearInterval(interval)
    }
  }, [refresh])

  return { backend, database, loading, checkedAt, refresh }
}
