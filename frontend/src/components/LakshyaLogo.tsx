// The Lakshya mark (from the brand kit, docs/BRAND.md).
//   <LakshyaLogo size={40} />               static
//   <LakshyaLogo size={40} animated />      road rolls, eye blinks, target pulses
//   <LakshyaLogo size={40} withWordmark />  icon + "lakshya" (Unbounded font)

const ROAD = 'M53.4,109.7 C70.5,121.4 85.3,93.2 114.2,102.2 L111.8,109.8 C90.7,102.8 77.5,134.6 46.6,126.3 Z'
const LANE = 'M56 119 C 75 126.5, 88 100, 109 105.4'

const css = `
  .lk-anim .lk-lane  { animation: lk-road 1.8s linear infinite; }
  .lk-anim .lk-eye   { animation: lk-blink 5.5s infinite; transform-origin: 41px 48px; }
  .lk-anim .lk-pulse { animation: lk-ring 2.2s ease-out infinite; transform-origin: 125px 106px; }
  @keyframes lk-road  { to { stroke-dashoffset: -26; } }
  @keyframes lk-blink { 0%, 88%, 100% { transform: scaleY(1); } 92% { transform: scaleY(.08); } }
  @keyframes lk-ring  { 0% { transform: scale(.8); opacity: .9; } 100% { transform: scale(1.55); opacity: 0; } }
  @media (prefers-reduced-motion: reduce) { .lk-anim * { animation: none !important; } .lk-pulse { display: none; } }
`

// Brand rule: below 32px use the bolder favicon mark, which stays clear at small sizes.
function SmallMark({ size, decorative }: { size: number; decorative: boolean }) {
  return (
    <svg width={size} height={size} viewBox="0 0 160 160" role={decorative ? undefined : 'img'}
      aria-label={decorative ? undefined : 'Lakshya'} aria-hidden={decorative || undefined}>
      <rect width="160" height="160" rx="38" fill="#002FA7" />
      <path d="M50 120 C 74 130, 88 98, 112 106" fill="none" stroke="#00135C" strokeWidth="22" />
      <rect x="28" y="56" width="26" height="74" rx="3" fill="#FFFFFF" />
      <circle cx="41" cy="46" r="20" fill="#FFFFFF" stroke="#060A1F" strokeWidth="5" />
      <circle cx="46" cy="51" r="8" fill="#060A1F" />
      <circle cx="126" cy="106" r="16" fill="#D4FF3A" />
    </svg>
  )
}

type Props = { size?: number; animated?: boolean; withWordmark?: boolean; wordmarkColor?: string; decorative?: boolean }

export default function LakshyaLogo({ size = 40, animated = false, withWordmark = false, wordmarkColor = '#FFFFFF', decorative = false }: Props) {
  const icon = size < 32 ? <SmallMark size={size} decorative={decorative} /> : (
    <svg width={size} height={size} viewBox="0 0 160 160" className={animated ? 'lk-anim' : undefined}
      role={decorative ? undefined : 'img'} aria-label={decorative ? undefined : 'Lakshya'} aria-hidden={decorative || undefined}>
      {animated && <style>{css}</style>}
      <rect width="160" height="160" rx="38" fill="#002FA7" />
      <path d={ROAD} fill="#00135C" stroke="#FFFFFF" strokeWidth="1.3" strokeLinejoin="round" />
      <path className="lk-lane" d={LANE} fill="none" stroke="#FFFFFF" strokeWidth="1.9"
        strokeDasharray="7 5 6 5 5 5 4 5 3 5 2 5" strokeLinecap="round" />
      <rect x="32.5" y="54" width="17" height="72.5" rx="2" fill="#FFFFFF" />
      <g className="lk-eye">
        <circle cx="41" cy="48" r="13.5" fill="#FFFFFF" stroke="#060A1F" strokeWidth="3" />
        <circle cx="44.6" cy="51.4" r="5.4" fill="#060A1F" />
        <circle cx="43.2" cy="49.8" r="1.5" fill="#FFFFFF" />
      </g>
      {animated && <circle className="lk-pulse" cx="125" cy="106" r="12.5" fill="none" stroke="#D4FF3A" strokeWidth="1.6" />}
      <circle cx="125" cy="106" r="12.5" fill="none" stroke="#D4FF3A" strokeWidth="1.6" />
      <circle cx="125" cy="106" r="7.5" fill="#D4FF3A" />
    </svg>
  )
  if (!withWordmark) return icon
  return (
    <span style={{ display: 'inline-flex', alignItems: 'center', gap: size * 0.3 }}>
      {icon}
      <span style={{ fontFamily: 'Unbounded, sans-serif', fontWeight: 900, fontSize: size * 0.52, letterSpacing: '-0.03em', color: wordmarkColor, lineHeight: 1 }}>
        lakshya
      </span>
    </span>
  )
}
