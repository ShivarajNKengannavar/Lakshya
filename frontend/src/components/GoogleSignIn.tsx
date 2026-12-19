import { useEffect, useRef, useState } from 'react'
import { ArrowRight } from 'lucide-react'

type TokenResponse = { access_token?: string; error?: string; error_description?: string }
type TokenClient = { requestAccessToken: (options?: { prompt?: string }) => void }
type GoogleOAuth = {
  accounts: { oauth2: {
    initTokenClient: (config: {
      client_id: string
      scope: string
      callback: (response: TokenResponse) => void
      error_callback?: (error: { type?: string; message?: string }) => void
    }) => TokenClient
  } }
}
declare global { interface Window { google?: GoogleOAuth } }
type Props = { onCredential: (token: string) => Promise<void>; busy: boolean }

/** Official four-colour Google "G" (per Google's sign-in branding guidelines). */
function GoogleMark() {
  return <svg viewBox="0 0 48 48" width="22" height="22" aria-hidden="true">
    <path fill="#EA4335" d="M24 9.5c3.54 0 6.71 1.22 9.21 3.6l6.85-6.85C35.9 2.38 30.47 0 24 0 14.62 0 6.51 5.38 2.56 13.22l7.98 6.19C12.43 13.72 17.74 9.5 24 9.5z"/>
    <path fill="#4285F4" d="M46.98 24.55c0-1.57-.15-3.09-.38-4.55H24v9.02h12.94c-.58 2.96-2.26 5.48-4.78 7.18l7.73 6c4.51-4.18 7.09-10.36 7.09-17.65z"/>
    <path fill="#FBBC05" d="M10.53 28.59c-.48-1.45-.76-2.99-.76-4.59s.27-3.14.76-4.59l-7.98-6.19C.92 16.46 0 20.12 0 24c0 3.88.92 7.54 2.56 10.78l7.97-6.19z"/>
    <path fill="#34A853" d="M24 48c6.48 0 11.93-2.13 15.89-5.81l-7.73-6c-2.15 1.45-4.92 2.3-8.16 2.3-6.26 0-11.57-4.22-13.47-9.91l-7.98 6.19C6.51 42.62 14.62 48 24 48z"/>
  </svg>
}

/**
 * Custom "Continue with Google" button using Google's OAuth token client (Google Identity Services).
 * Clicking opens Google's own account chooser in a popup; Google returns a short-lived access token
 * (scopes: openid email) which the backend verifies with Google before admitting the owner.
 */
export default function GoogleSignIn({ onCredential, busy }: Props) {
  const client = useRef<TokenClient | null>(null)
  const [ready, setReady] = useState(false)
  const [waiting, setWaiting] = useState(false)
  const [error, setError] = useState('')

  useEffect(() => {
    let active = true
    const clientId = import.meta.env.VITE_GOOGLE_CLIENT_ID
    if (!clientId) return
    const setup = () => {
      if (!active || !window.google?.accounts?.oauth2) return
      client.current = window.google.accounts.oauth2.initTokenClient({
        client_id: clientId,
        scope: 'openid email',
        callback: response => {
          setWaiting(false)
          if (response.error || !response.access_token) {
            setError(response.error === 'access_denied' ? 'Google sign-in was cancelled.' : 'Google did not complete the sign-in. Please try again.')
            return
          }
          setError('')
          // A rejected sign-in is reported once by the parent screen, not here as well.
          void onCredential(response.access_token).catch(() => {})
        },
        error_callback: failure => {
          setWaiting(false)
          if (failure.type === 'popup_closed') return
          setError(failure.type === 'popup_failed_to_open'
            ? 'Your browser blocked the Google window. Allow pop-ups for this site and try again.'
            : 'Google sign-in could not start. Please try again.')
        },
      })
      setReady(true)
    }
    let script = document.getElementById('jobpilot-google-identity') as HTMLScriptElement | null
    if (window.google?.accounts?.oauth2) {
      const timer = window.setTimeout(setup, 0)
      return () => { active = false; window.clearTimeout(timer) }
    }
    if (!script) {
      script = document.createElement('script')
      script.id = 'jobpilot-google-identity'
      script.src = 'https://accounts.google.com/gsi/client'
      script.async = true
      script.defer = true
      document.head.appendChild(script)
    }
    const failed = () => { if (active) setError('Google sign-in could not load. Check your connection and reload.') }
    script.addEventListener('load', setup)
    script.addEventListener('error', failed)
    return () => { active = false; script?.removeEventListener('load', setup); script?.removeEventListener('error', failed) }
  }, [onCredential])

  const start = () => {
    if (!client.current || busy) return
    setError('')
    setWaiting(true)
    // Always show the account chooser so another signed-in Google account is never used by accident.
    client.current.requestAccessToken({ prompt: 'select_account' })
  }

  const label = busy ? 'Verifying your account…' : waiting ? 'Waiting for Google…' : ready ? 'Continue with Google' : 'Loading Google…'
  return <div className="jp-auth-google">
    <button type="button" className={'jp-gbtn' + (busy || waiting ? ' is-busy' : '')} onClick={start} disabled={!ready || busy}
      aria-describedby="jp-gbtn-note">
      <span className="jp-gbtn-logo"><GoogleMark /></span>
      <span className="jp-gbtn-label">{label}</span>
      <span className="jp-gbtn-go" aria-hidden="true">{busy || waiting ? <span className="jp-gbtn-spin" /> : <ArrowRight size={19} strokeWidth={2.5} />}</span>
    </button>
    <span id="jp-gbtn-note" className="jp-gbtn-note">Opens Google's secure account chooser. JobPilot only receives your verified email.</span>
    {error && <span role="alert" className="jp-auth-error">{error}</span>}
  </div>
}
