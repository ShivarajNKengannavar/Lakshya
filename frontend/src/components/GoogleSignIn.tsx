import { useEffect, useRef, useState } from 'react'
type CredentialResponse = { credential?: string }
type GoogleIdentity = {
  accounts: { id: {
    initialize: (config: { client_id: string; callback: (response: CredentialResponse) => void; auto_select?: boolean }) => void
    renderButton: (element: HTMLElement, options: { theme: string; size: string; shape: string; text: string; width: number }) => void
    cancel: () => void
    disableAutoSelect: () => void
  } }
}
declare global { interface Window { google?: GoogleIdentity } }
type Props = { onCredential: (token: string) => Promise<void>; busy: boolean }

export default function GoogleSignIn({ onCredential, busy }: Props) {
  const element = useRef<HTMLDivElement>(null)
  const [error, setError] = useState('')
  useEffect(() => {
    let active = true
    const clientId = import.meta.env.VITE_GOOGLE_CLIENT_ID
    if (!clientId) return
    const setup = () => {
      if (!active || !window.google || !element.current) return
      element.current.replaceChildren()
      window.google.accounts.id.initialize({
        client_id: clientId, auto_select: false,
        callback: response => {
          if (!response.credential) { setError('Google did not return a credential.'); return }
          setError('')
          void onCredential(response.credential).catch(() => {
            // The parent login form displays backend authentication failures.
            // Avoid showing the same error twice.
          })
        },
      })
      window.google.accounts.id.renderButton(element.current, {
        theme:'outline',size:'large',shape:'pill',text:'signin_with',width:300,
      })
    }
    if (window.google) setup()
    else {
      let script = document.getElementById('jobpilot-google-identity') as HTMLScriptElement | null
      if (!script) {
        script=document.createElement('script')
        script.id='jobpilot-google-identity'
        script.src='https://accounts.google.com/gsi/client'
        script.async=true
        script.defer=true
        document.head.appendChild(script)
      }
      script.addEventListener('load',setup)
      script.addEventListener('error',()=>{if(active)setError('Google Sign-In could not load. Check your connection.')})
      return ()=>{active=false;script?.removeEventListener('load',setup)}
    }
    return ()=>{active=false}
  },[onCredential])
  return <div style={{marginTop:24,display:'grid',justifyItems:'center',gap:12}}>
    <div ref={element} aria-label="Sign in with Google"/>
    {busy&&<span style={{fontSize:12,color:'#a8bad8'}}>Checking your Google identity…</span>}
    {error&&<span role="alert" style={{fontSize:12,color:'#ffaaa9'}}>{error}</span>}
    <p style={{fontSize:12,lineHeight:1.6,color:'#8ea0bd'}}>Only the Google account authorized by the JobPilot owner can access this private workspace.</p>
  </div>
}
