import { StrictMode, createElement, Component } from 'react'
import type { ReactNode, ErrorInfo } from 'react'
import { createRoot } from 'react-dom/client'
import './index.css'

// Google sign-in only accepts registered origins, and Google does not allow raw IP addresses.
// Opening the dev server as 127.0.0.1 would fail with origin_mismatch, so use localhost instead.
if (import.meta.env.VITE_GOOGLE_CLIENT_ID && location.hostname === '127.0.0.1') {
  location.replace(location.href.replace('//127.0.0.1', '//localhost'))
}

type BoundaryProps = { children: ReactNode }
type BoundaryState = { error: string | null }

class AppBoundary extends Component<BoundaryProps, BoundaryState> {
  state: BoundaryState = { error: null }

  static getDerivedStateFromError(error: Error): BoundaryState {
    return { error: error.message || 'Unknown rendering error' }
  }
  componentDidCatch(error: Error, info: ErrorInfo) {
    console.error('Lakshya render failure', error, info.componentStack)
  }
  render() {
    return this.state.error
      ? createElement(StartupProblem, { message: this.state.error })
      : this.props.children
  }
}

/** Shown only when Lakshya really fails to start: plain words first, technical details folded away. */
function StartupProblem({ message }: { message: string }) {
  const light = document.documentElement.dataset.theme === 'light'
  const c = light ? { bg: '#f5f0e6', card: '#fcf9f2', text: '#0b1533', muted: '#4f5569', border: 'rgba(74,58,32,.16)', code: '#f1ebdf' }
    : { bg: '#090e1a', card: '#141e34', text: '#f4f6ff', muted: '#b3c0da', border: 'rgba(178,197,255,.16)', code: '#0b1426' }
  return createElement('main', {
    style: { minHeight: '100vh', background: c.bg, color: c.text, display: 'grid', placeItems: 'center', padding: 22, fontFamily: 'system-ui, -apple-system, "Segoe UI", sans-serif' },
  }, createElement('section', {
    role: 'alert', style: { width: 'min(100%, 460px)', border: '1px solid ' + c.border, borderRadius: 20, padding: 30, background: c.card, textAlign: 'center' },
  }, [
    createElement('h1', { key: 'title', style: { fontSize: 21, margin: '0 0 10px' } }, "Lakshya couldn't open"),
    createElement('p', { key: 'desc', style: { color: c.muted, lineHeight: 1.6, margin: '0 0 20px', fontSize: 15 } },
      'Check your internet connection and try again. Your data is safe.'),
    createElement('button', { key: 'reload', type: 'button', onClick: () => location.reload(),
      style: { background: '#d4ff3a', color: '#091643', border: 0, borderRadius: 25, padding: '12px 22px', fontWeight: 800, fontSize: 14, cursor: 'pointer' } }, 'Try again'),
    createElement('details', { key: 'details', style: { marginTop: 18, textAlign: 'left', color: c.muted, fontSize: 12 } }, [
      createElement('summary', { key: 's', style: { cursor: 'pointer' } }, 'Details'),
      createElement('pre', { key: 'm', style: { background: c.code, padding: 12, borderRadius: 10, whiteSpace: 'pre-wrap', overflowWrap: 'anywhere', marginTop: 8 } }, message),
    ]),
  ]))
}

const target = document.getElementById('root')
if (!target) throw new Error('Missing React root')
const root = createRoot(target)
// The branded loading screen in index.html stays visible until the app (or a real error) renders.

// Import the application AFTER the boot screen is mounted. Static imports would
// prevent any diagnostic UI from running if a child module failed to compile.
import('./App')
  .then(({ default: App }) => {
    root.render(createElement(StrictMode, null,
      createElement(AppBoundary, null, createElement(App))))
    requestAnimationFrame(() => document.documentElement.classList.remove('from-intro'))
  })
  .catch((error: unknown) => {
    const message = error instanceof Error ? error.message : String(error)
    console.error('Lakshya module import failed:', error)
    root.render(createElement(StartupProblem, { message }))
  })

// Registration is optional. The worker does not cache personal API responses.
if (import.meta.env.PROD && 'serviceWorker' in navigator) {
  window.addEventListener('load', () => { void navigator.serviceWorker.register('/sw.js').catch(error => console.warn('PWA registration failed', error)) })
}

export { StartupProblem }
