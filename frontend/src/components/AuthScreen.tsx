import type { FormEvent } from 'react'
import LakshyaLogo from './LakshyaLogo'
import { AlertTriangle, ArrowRight, ClipboardCheck, Clock3, KeyRound, Lock, Radar, ShieldCheck, Sparkles } from 'lucide-react'
import GoogleSignIn from './GoogleSignIn'
import './auth.css'

type Props = {
  google: boolean
  busy: boolean
  error: string
  accessInput: string
  onAccessInput: (value: string) => void
  onSubmitKey: (event: FormEvent<HTMLFormElement>) => void
  onCredential: (token: string) => Promise<void>
}

const TICKER = ['Real openings', 'Honest AI matching', 'Every application tracked', 'Nothing submitted without you', 'Your data, your database']

/**
 * First screen of the app. Left: a Klein-blue poster that sells the product. Right: one clear way in.
 * The preview tiles are illustrative UI, not data: nothing about the owner is shown before sign-in.
 */
export default function AuthScreen({ google, busy, error, accessInput, onAccessInput, onSubmitKey, onCredential }: Props) {
  const trust = google
    ? [
        { icon: Lock, title: 'Owner only', body: 'Every other Google account is refused.' },
        { icon: ShieldCheck, title: 'Verified on the server', body: 'Google confirms your account before anything loads.' },
        { icon: Clock3, title: 'Hourly sessions', body: 'Your sign-in renews with a single click.' },
      ]
    : [
        { icon: Lock, title: 'Owner only', body: 'The key must match the one the server started with.' },
        { icon: ShieldCheck, title: 'Never stored on disk', body: 'Held in this tab only, sent over your local connection.' },
        { icon: Clock3, title: 'Cleared on close', body: 'Closing the browser locks the workspace again.' },
      ]

  return (
    <main className="jp-auth">
      <section className="jp-auth-poster" aria-label="About Lakshya">
        <header className="jp-auth-brand">
          <LakshyaLogo size={40} tile={false} theme="dark" animated decorative />
          <span className="jp-wordmark">lakshya</span>
        </header>

        <div className="jp-auth-copy">
          <div className="jp-auth-kicker"><span aria-hidden="true" />Private career workspace</div>
          <h1>Your next<br />move stays<br /><span className="jp-auth-highlight">yours.</span></h1>
          <p>Real openings, honest AI matching and every application tracked, in a workspace only you can open.</p>
        </div>

        <div className="jp-auth-stage" aria-hidden="true">
          <div className="jp-auth-orb"><i /><i /><i /><b /></div>
          <div className="jp-auth-tile jp-auth-tile-radar">
            <div className="jp-auth-tile-head"><Radar size={15} /><span>Opportunity radar</span><em>Entry · IN</em></div>
            {['#d4ff3a', '#ffffff', '#9db4ff'].map(color => (
              <div className="jp-auth-row" key={color}><span style={{ background: color }} /><div><u /><u /></div></div>
            ))}
          </div>
          <div className="jp-auth-tile jp-auth-tile-match">
            <div className="jp-auth-tile-head"><Sparkles size={15} /><span>Evidence-based match</span></div>
            <div className="jp-auth-chips"><span className="on">Strength</span><span className="on">Strength</span><span>Gap</span></div>
            <u /><u className="short" />
          </div>
          <div className="jp-auth-tile jp-auth-tile-status">
            <ClipboardCheck size={16} /><span>Application</span><em>Interview</em>
          </div>
        </div>

        <div className="jp-auth-ticker" aria-hidden="true">
          <div>{[...TICKER, ...TICKER].map((item, i) => <span key={i}>{item}<b>✦</b></span>)}</div>
        </div>
      </section>

      <section className="jp-auth-panel">
        <div className="jp-auth-form">
          <div className="jp-auth-step">Sign in</div>
          <h2>{google ? 'Welcome back.' : 'Unlock Lakshya.'}</h2>
          <p className="jp-auth-lede">{google
            ? 'Continue with the Google account that owns this workspace.'
            : 'Enter the access key your backend was started with.'}</p>

          {google
            ? <GoogleSignIn onCredential={onCredential} busy={busy} />
            : <form className="jp-auth-key" onSubmit={onSubmitKey}>
                <label htmlFor="jp-access">Access key</label>
                <div className="jp-auth-input"><KeyRound size={18} aria-hidden="true" />
                  <input id="jp-access" autoComplete="off" type="password" required value={accessInput}
                    onChange={e => onAccessInput(e.target.value)} placeholder="Paste your private access key" />
                </div>
                <button type="submit" className="jp-cta jp-auth-submit" disabled={busy}>
                  {busy ? 'Checking…' : 'Unlock workspace'} <ArrowRight size={17} />
                </button>
              </form>}

          {error && <div role="alert" className="jp-auth-error"><AlertTriangle size={17} aria-hidden="true" /><span>{error}</span></div>}

          <ul className="jp-auth-trust">
            {trust.map(({ icon: Icon, title, body }) => (
              <li key={title}><span className="jp-auth-trust-icon"><Icon size={15} /></span><div><strong>{title}</strong><small>{body}</small></div></li>
            ))}
          </ul>
        </div>
        <footer className="jp-auth-foot">Lakshya · Single-owner workspace · Data stays in your database · <a className="jp-intro-link" href="/intro.html?app"><i aria-hidden="true">▶</i>Watch the intro</a></footer>
      </section>
    </main>
  )
}
