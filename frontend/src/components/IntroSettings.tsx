import { Check, Play } from 'lucide-react'

import { INTRO_MODE_KEY, type IntroMode } from './introMode'

const OPTIONS: { value: IntroMode; label: string; hint: string }[] = [
  { value: 'auto', label: 'Full first, then short', hint: 'The full film on your first visit, then a 2-second version in each new tab.' },
  { value: 'full', label: 'Always full', hint: 'The full film every time you open Lakshya in a new tab.' },
  { value: 'short', label: 'Always short', hint: 'Just the 2-second version: the arrow hits and the logo appears.' },
  { value: 'off', label: 'Off', hint: 'Lakshya opens straight away.' },
]

export default function IntroSettings({ mode, onChange }: { mode: IntroMode; onChange: (m: IntroMode) => void }) {
  const choose = (m: IntroMode) => {
    try { localStorage.setItem(INTRO_MODE_KEY, m) } catch { /* storage blocked: choice lasts this visit only */ }
    onChange(m)
  }
  return <div className="jp-intro-settings">
    <div className="jp-intro-head">
      <strong>Intro film</strong>
      <a className="jp-outline-action" href="/intro.html?app"><Play size={15} /> Watch the intro</a>
    </div>
    <div className="jp-theme-options jp-intro-options" role="radiogroup" aria-label="When the intro plays">
      {OPTIONS.map(o => <button type="button" key={o.value} role="radio" aria-checked={mode === o.value}
        className={mode === o.value ? 'selected' : ''} onClick={() => choose(o.value)}>
        <span>{o.label}<small>{o.hint}</small></span>{mode === o.value && <Check size={16} />}
      </button>)}
    </div>
    <p className="jp-intro-note">Saved in this browser. The intro never plays if your device asks for reduced motion.</p>
  </div>
}
