// The Lakshya mark (brand kit v2, docs/BRAND.md).
//   <LakshyaLogo size={36} tile={false} theme="dark" />   transparent, on dark UI (sidebar, header)
//   <LakshyaLogo size={36} tile={false} theme="light" />  transparent, on white pages
//   <LakshyaLogo size={36} tile={false} theme="auto" />   follows data-theme / class on <html>, else the system
//   <LakshyaLogo size={64} />                             with the blue tile (app-icon style)
//   add animated (road rolls, eye blinks, target pulses), withWordmark ("lakshya"), decorative (hidden from screen readers)

const ROAD = 'M53.4,109.7 C70.5,121.4 85.3,93.2 114.2,102.2 L111.8,109.8 C90.7,102.8 77.5,134.6 46.6,126.3 Z'
const LANE = 'M56 119 C 75 126.5, 88 100, 109 105.4'
const DASH = '7 5 6 5 5 5 4 5 3 5 2 5'

type Colors = { road: string; lane: string; stem: string; dot: string; ring: string; text: string }
const THEMES: Record<'dark' | 'light', Colors> = {
  dark: { road: '#A9B8FF', lane: '#002FA7', stem: '#FFFFFF', dot: '#D4FF3A', ring: '#D4FF3A', text: '#FFFFFF' },
  light: { road: '#002FA7', lane: '#FFFFFF', stem: '#060A1F', dot: '#9BC400', ring: '#7FA300', text: '#060A1F' },
}
const AUTO: Colors = { road: 'var(--lk-road)', lane: 'var(--lk-lane)', stem: 'var(--lk-stem)', dot: 'var(--lk-dot)', ring: 'var(--lk-ring)', text: 'var(--lk-text)' }
const autoCss = `
  .lk-auto { --lk-road:#A9B8FF; --lk-lane:#002FA7; --lk-stem:#FFFFFF; --lk-dot:#D4FF3A; --lk-ring:#D4FF3A; --lk-text:#FFFFFF; }
  @media (prefers-color-scheme: light) {
    :root:not(.dark):not([data-theme="dark"]) .lk-auto { --lk-road:#002FA7; --lk-lane:#FFFFFF; --lk-stem:#060A1F; --lk-dot:#9BC400; --lk-ring:#7FA300; --lk-text:#060A1F; }
  }
  html.light .lk-auto, html[data-theme="light"] .lk-auto, body.light .lk-auto, body[data-theme="light"] .lk-auto {
    --lk-road:#002FA7; --lk-lane:#FFFFFF; --lk-stem:#060A1F; --lk-dot:#9BC400; --lk-ring:#7FA300; --lk-text:#060A1F; }
  html.dark .lk-auto, html[data-theme="dark"] .lk-auto, body.dark .lk-auto, body[data-theme="dark"] .lk-auto {
    --lk-road:#A9B8FF; --lk-lane:#002FA7; --lk-stem:#FFFFFF; --lk-dot:#D4FF3A; --lk-ring:#D4FF3A; --lk-text:#FFFFFF; }
`
const css = `
  .lk-anim .lk-lane  { animation: lk-road 1.8s linear infinite; }
  .lk-anim .lk-eye   { animation: lk-blink 5.5s infinite; transform-origin: 41px 48px; }
  .lk-anim .lk-pulse { animation: lk-ring 2.2s ease-out infinite; transform-origin: 125px 106px; }
  @keyframes lk-road  { to { stroke-dashoffset: -26; } }
  @keyframes lk-blink { 0%, 88%, 100% { transform: scaleY(1); } 92% { transform: scaleY(.08); } }
  @keyframes lk-ring  { 0% { transform: scale(.8); opacity: .9; } 100% { transform: scale(1.55); opacity: 0; } }
  @media (prefers-reduced-motion: reduce) { .lk-anim * { animation: none !important; } .lk-pulse { display: none; } }
`

// Brand rule: below 32px use the bolder favicon mark (tile version), which stays clear at small sizes.
function SmallMark({ size, decorative }: { size: number; decorative: boolean }) {
  return (
    <svg width={size} height={size} viewBox="0 0 160 160" role={decorative ? undefined : 'img'}
      aria-label={decorative ? undefined : 'Lakshya'} aria-hidden={decorative || undefined}>
      <rect width="160" height="160" rx="38" fill="#002FA7" />
      <path d="M50 114 C 72 132, 90 92, 114 103" fill="none" stroke="#A9B8FF" strokeWidth="22" />
      <rect x="28" y="56" width="26" height="74" rx="3" fill="#FFFFFF" />
      <circle cx="41" cy="46" r="20" fill="#FFFFFF" stroke="#060A1F" strokeWidth="5" />
      <circle cx="46" cy="51" r="8" fill="#060A1F" />
      <circle cx="127" cy="104" r="16" fill="#D4FF3A" />
    </svg>
  )
}

type Props = { size?: number; tile?: boolean; theme?: 'dark' | 'light' | 'auto'; animated?: boolean; withWordmark?: boolean; decorative?: boolean }

export default function LakshyaLogo({ size = 40, tile = true, theme = 'dark', animated = false, withWordmark = false, decorative = false }: Props) {
  const auto = !tile && theme === 'auto'
  const t = auto ? AUTO : THEMES[tile || theme === 'auto' ? 'dark' : theme] // the blue tile always uses the dark-background colours
  const viewBox = tile ? '0 0 160 160' : '20 30 120 105'
  const width = tile ? size : size * (120 / 105)
  const a11y = decorative ? { 'aria-hidden': true } : { role: 'img', 'aria-label': 'Lakshya' }
  const icon = tile && size < 32 ? <SmallMark size={size} decorative={decorative} /> : (
    <svg width={width} height={size} viewBox={viewBox} {...a11y}
      className={[animated && 'lk-anim', auto && 'lk-auto'].filter(Boolean).join(' ') || undefined}>
      {animated && <style>{css}</style>}
      {auto && <style>{autoCss}</style>}
      {tile && <rect width="160" height="160" rx="38" fill="#002FA7" />}
      <path d={ROAD} fill={t.road} />
      <path className="lk-lane" d={LANE} fill="none" stroke={t.lane} strokeWidth="2.2" strokeDasharray={DASH} strokeLinecap="round" />
      <rect x="32.5" y="54" width="17" height="72.5" rx="2" fill={t.stem} />
      <g className="lk-eye">
        <circle cx="41" cy="48" r="13.5" fill="#FFFFFF" stroke="#060A1F" strokeWidth="3" />
        <circle cx="44.6" cy="51.4" r="5.4" fill="#060A1F" />
        <circle cx="43.2" cy="49.8" r="1.5" fill="#FFFFFF" />
      </g>
      {animated && <circle className="lk-pulse" cx="125" cy="106" r="12.5" fill="none" stroke={t.ring} strokeWidth="1.6" />}
      <circle cx="125" cy="106" r="12.5" fill="none" stroke={t.ring} strokeWidth="1.6" />
      <circle cx="125" cy="106" r="7.5" fill={t.dot} />
    </svg>
  )
  if (!withWordmark) return icon
  return (
    <span className={auto ? 'lk-auto' : undefined} style={{ display: 'inline-flex', alignItems: 'center', gap: size * 0.28 }}>
      {auto && <style>{autoCss}</style>}
      {icon}
      <span style={{ fontFamily: 'Unbounded, sans-serif', fontWeight: 900, fontSize: size * 0.58, letterSpacing: '-0.03em', color: tile ? THEMES[theme === 'light' ? 'light' : 'dark'].text : t.text, lineHeight: 1 }}>
        lakshya
      </span>
    </span>
  )
}
