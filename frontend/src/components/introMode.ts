// How the intro film plays when Lakshya opens. The small script in index.html reads the same key.
export const INTRO_MODE_KEY = 'lakshya-intro-mode'
export type IntroMode = 'auto' | 'full' | 'short' | 'off'

export function readIntroMode(): IntroMode {
  try {
    const v = localStorage.getItem(INTRO_MODE_KEY)
    return v === 'full' || v === 'short' || v === 'off' ? v : 'auto'
  } catch { return 'auto' }
}
