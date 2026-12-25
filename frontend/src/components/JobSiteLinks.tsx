import { useMemo, useState } from 'react'
import { ExternalLink } from 'lucide-react'
import type { Candidate } from '../services/api'

/**
 * One-click searches on the big job sites (LinkedIn, Naukri, Indeed, Internshala, ...), pre-filled with the
 * owner's target role and city, newest first where the site supports it. Plain links the owner clicks:
 * Lakshya does not read, scrape or automate these sites.
 */
type Site = { name: string; hint: string; url: (q: Query) => string }
type Query = { role: string; place: string; remote: boolean; entry: boolean; country: string }

const e = encodeURIComponent
const slug = (s: string) => s.toLowerCase().normalize('NFKD').replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '')
/** Sites whose own search links are not stable enough: a Google search limited to that site always works. */
const viaGoogle = (domain: string) => (q: Query) =>
  `https://www.google.com/search?q=${e(`site:${domain} ${q.role}${q.place && !q.remote ? ' ' + q.place : ''}${q.remote ? ' remote' : ''}`)}&tbs=qdr:w`

const SITES: Site[] = [
  { name: 'Google Jobs', hint: 'all sites at once', url: q => `https://www.google.com/search?q=${e(`${q.role} jobs ${q.remote ? 'remote' : q.place ? 'in ' + q.place : ''}`.trim())}&ibp=htl;jobs` },
  { name: 'LinkedIn', hint: 'last 24 hours', url: q =>
    `https://www.linkedin.com/jobs/search/?keywords=${e(q.role)}&location=${e(q.remote ? (q.country === 'IN' ? 'India' : '') : q.place)}&f_TPR=r86400&sortBy=DD${q.remote ? '&f_WT=2' : ''}${q.entry ? '&f_E=1%2C2' : ''}` },
  { name: 'Naukri', hint: 'last day', url: q =>
    `https://www.naukri.com/${slug(q.role)}-jobs${q.place && !q.remote ? '-in-' + slug(q.place) : ''}?k=${e(q.role)}${q.place && !q.remote ? '&l=' + e(q.place) : ''}&jobAge=1${q.remote ? '&wfhType=2' : ''}${q.entry ? '&experience=0' : ''}` },
  { name: 'Indeed', hint: 'last 24 hours', url: q =>
    `https://${q.country === 'IN' ? 'in' : 'www'}.indeed.com/jobs?q=${e(q.role)}&l=${e(q.remote ? 'Remote' : q.place)}&fromage=1&sort=date` },
  { name: 'Internshala', hint: 'jobs', url: q => `https://internshala.com/jobs/keywords-${slug(q.role)}/` },
  { name: 'Internshala', hint: 'internships', url: q => `https://internshala.com/internships/keywords-${slug(q.role)}/` },
  { name: 'Glassdoor', hint: 'company reviews', url: q =>
    `https://www.glassdoor.${q.country === 'IN' ? 'co.in' : 'com'}/Job/jobs.htm?sc.keyword=${e(q.role)}&locKeyword=${e(q.remote ? 'Remote' : q.place)}` },
  { name: 'Foundit', hint: 'formerly Monster', url: q => `https://www.foundit.in/srp/results?query=${e(q.role)}${q.place && !q.remote ? '&locations=' + e(q.place) : ''}` },
  { name: 'Shine', hint: 'India', url: q => `https://www.shine.com/job-search/${slug(q.role)}-jobs${q.place && !q.remote ? '-in-' + slug(q.place) : ''}` },
  { name: 'Wellfound', hint: 'startups', url: viaGoogle('wellfound.com') },
  { name: 'Instahyre', hint: 'past week', url: viaGoogle('instahyre.com') },
  { name: 'Cutshort', hint: 'past week', url: viaGoogle('cutshort.io') },
  { name: 'Hirist', hint: 'tech · past week', url: viaGoogle('hirist.tech') },
]

const split = (s: string) => s.split(/[,;\n|]/).map(x => x.trim()).filter(Boolean)

export default function JobSiteLinks({ profile, onEditProfile }: { profile: Candidate; onEditProfile: () => void }) {
  const roles = useMemo(() => split(profile.roles || ''), [profile.roles])
  const places = useMemo(() => {
    const list = split(profile.locations || '')
    return list.length ? list : split(profile.location || '').slice(0, 1)
  }, [profile.locations, profile.location])
  const [role, setRole] = useState(0)
  const [place, setPlace] = useState(0)

  if (!roles.length) return (
    <section className="jp-sites">
      <div className="jp-sites-head"><div><div className="jp-eyebrow">OTHER JOB SITES</div><h3>Search LinkedIn, Naukri, Indeed and more in one click.</h3></div></div>
      <p className="jp-sites-note">Add your target roles in Profile and Lakshya prepares the searches for you.</p>
      <button type="button" className="jp-outline-action" onClick={onEditProfile}>Add target roles</button>
    </section>
  )

  const r = roles[Math.min(role, roles.length - 1)]
  const p = places.length ? places[Math.min(place, places.length - 1)] : ''
  const q: Query = { role: r, place: p, remote: /^remote$/i.test(p), entry: profile.experienceLevel === 'ENTRY', country: profile.discoveryCountry || '' }

  return (
    <section className="jp-sites" aria-label="Search other job sites">
      <div className="jp-sites-head">
        <div><div className="jp-eyebrow">OTHER JOB SITES</div><h3>Search LinkedIn, Naukri, Indeed and more in one click.</h3></div>
        <div className="jp-sites-pick">
          {roles.length > 1 && <label><span>Role</span><select value={role} onChange={ev => setRole(Number(ev.target.value))}>{roles.map((x, i) => <option key={x} value={i}>{x}</option>)}</select></label>}
          {places.length > 1 && <label><span>Where</span><select value={place} onChange={ev => setPlace(Number(ev.target.value))}>{places.map((x, i) => <option key={x} value={i}>{x}</option>)}</select></label>}
        </div>
      </div>
      <p className="jp-sites-note">Opens each site's own search for <strong>{r}</strong>{p ? <> · <strong>{p}</strong></> : null}, newest first where the site allows it. You apply on the site; <em>Copy my details</em> in Approvals fills most forms fast.</p>
      <div className="jp-sites-grid">
        {SITES.map(s => (
          <a key={s.name + s.hint} className="jp-site" href={s.url(q)} target="_blank" rel="noopener noreferrer">
            <span className="jp-site-name">{s.name}<ExternalLink size={13} aria-hidden="true"/></span>
            <small>{s.hint}</small>
          </a>
        ))}
      </div>
    </section>
  )
}
