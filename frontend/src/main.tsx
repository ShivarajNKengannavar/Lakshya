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

function StartupProblem({ message }: { message: string }) {
  return createElement('main', {
    style: { minHeight: '100vh', background: '#090e1a', color: '#fff', display: 'grid', placeItems: 'center', padding: 22, fontFamily: 'system-ui, sans-serif' },
  }, createElement('section', {
    style: { width: 'min(100%, 620px)', border: '1px solid #d4ff3a66', borderRadius: 19, padding: 32, background: '#141e34' },
  }, [
    createElement('h1', { key: 'brand', style: { fontSize: 29, margin: '0 0 20px' } }, 'lakshya'),
    createElement('h2', { key: 'title', style: { fontSize: 20 } }, 'The frontend could not start.'),
    createElement('p', { key: 'desc', style: { color: '#b7c7e7', lineHeight: 1.7 } },
      'The module loader returned an error. This is a frontend issue; it does not mean your database was deleted.'),
    createElement('pre', { key: 'error', style: { background: '#091528', padding: 18, borderRadius: 12, whiteSpace: 'pre-wrap', overflowWrap: 'anywhere', fontSize: 12 } }, message),
    createElement('button', { key: 'reload', type: 'button', onClick: () => location.reload(),
      style: { background: '#d4ff3a', border: 0, borderRadius: 25, padding: '12px 18px', fontWeight: 800, cursor: 'pointer' } }, 'Retry opening Lakshya'),
  ]))
}

const target = document.getElementById('root')
if (!target) throw new Error('Missing React root')
const root = createRoot(target)
const fromIntro = document.documentElement.classList.contains('from-intro')
if (!fromIntro) root.render(createElement(StartupProblem, { message: 'Loading your Lakshya workspace…' }))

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
