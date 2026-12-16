import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import type { ReactNode, ErrorInfo } from 'react'
import { Component } from 'react'
import './index.css'
import App from './App'

type BoundaryProps = { children: ReactNode }
type BoundaryState = { error: string | null }

class StartupBoundary extends Component<BoundaryProps, BoundaryState> {
  state: BoundaryState = { error: null }
  static getDerivedStateFromError(error: Error): BoundaryState {
    return { error: error?.message || 'Unidentified application error' }
  }
  componentDidCatch(error: Error, details: ErrorInfo) {
    console.error('JobPilot startup error:', error, details.componentStack)
  }
  render() {
    if (this.state.error) {
      return (
        <div style={{minHeight:'100vh',background:'#090e1a',color:'#f4f6ff',display:'grid',placeItems:'center',padding:22,fontFamily:'system-ui'}}>
          <section style={{maxWidth:580,border:'1px solid #d4ff3a55',padding:30,borderRadius:18,background:'#141e34'}}>
            <h1 style={{fontSize:27,margin:'0 0 12px'}}>jobpilot<span style={{color:'#d4ff3a'}}>.</span></h1>
            <h2 style={{fontSize:19}}>The workspace encountered an error.</h2>
            <p style={{fontSize:13,color:'#b5c5de',lineHeight:1.6}}>The interface couldn't start. The detailed message below can help identify the issue without losing any database records.</p>
            <pre style={{whiteSpace:'pre-wrap',overflowWrap:'anywhere',background:'#0b1529',padding:14,borderRadius:9,fontSize:12}}>{this.state.error}</pre>
            <button type="button" style={{background:'#d4ff3a',color:'#0b173a',border:0,borderRadius:25,padding:'11px 16px',fontWeight:700}} onClick={() => window.location.reload()}>Retry loading</button>
          </section>
        </div>
      )
    }
    return this.props.children
  }
}

const target = document.getElementById('root')
if (!target) {
  throw new Error('Missing React root element')
}
createRoot(target).render(
  <StrictMode>
    <StartupBoundary><App /></StartupBoundary>
  </StrictMode>,
)
