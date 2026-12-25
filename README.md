<picture>
  <source media="(prefers-color-scheme: dark)" srcset="frontend/public/lakshya-logo-on-dark.svg">
  <img src="frontend/public/lakshya-logo-on-light.svg" alt="Lakshya" height="56">
</picture>

**Only the jobs that fit you.**

Lakshya is a private job-search assistant that you run on your own computer. It finds new openings, keeps only the ones that match your roles and skills, and asks you to approve each one. When you approve a job, its browser extension can fill in the application for you. Nothing is sent without your approval.

Your profile, résumé and applications stay in your own database. There is no Lakshya server and no account to create.

<img src="docs/screenshots/approvals.png" alt="The Approvals page: a matched Java Developer job with Skip and Approve buttons" width="820">

## What it does

- **Finds jobs for you.** Searches public job feeds through their official APIs (Himalayas, Remotive, RemoteOK, Arbeitnow, plus Adzuna and Jooble with free keys) and companies' own job boards on Greenhouse, Lever, Ashby, Workable, SmartRecruiters and Recruitee. When it sees a company hiring for your roles, it adds that company's board by itself. No duplicates.
- **Keeps only the jobs that fit.** Compares each new listing with your target roles, skills and experience level, and shortlists at most 10 a day. You can change that number.
- **You approve or skip each one.** The Approvals page, and the notification bell, show each match and why it matched.
- **Fills applications** (optional). The cloud worker or the Chrome/Edge extension opens approved jobs on Greenhouse, Lever, Ashby, Workable and Recruitee and fills them from your profile and saved answers. Other jobs show as "Apply yourself", with a button that copies your details for pasting:
  - **Practice mode** (the default) fills the form and stops, so you check it and press Submit yourself.
  - **Auto-submit mode** submits only when every required question has a known answer. Otherwise it stops and asks you.
- **Approve from your phone** (optional). The Android app lets you swipe to approve or skip, follow auto-apply, and get notifications. It talks only to your own computer.
- **The right résumé for each job.** Keep up to 4 résumés (say "Backend Java" and "Full-stack"). Lakshya picks the best match for each job from your own words, with no AI, and you can change the pick.
- **Tracks your applications**, including the employer's confirmation when there is one.
- **Matches with local AI** (optional). [Ollama](https://ollama.com) on your own machine can write a match assessment based only on your real experience.

## What it does not do

- It never applies to a job you haven't approved.
- It doesn't log in to LinkedIn, Naukri, Indeed or other job sites, or automate them. Those sites forbid it, and accounts get banned.
- It doesn't solve CAPTCHAs, answer assessments or invent experience.
- It doesn't guess answers. Questions about demographics, consent, salary or visa that aren't in your saved answers are left for you.

**You are responsible for every application sent in your name.** Start in Practice mode, and read each filled form before switching to Auto-submit.

## Quick start

You need [Docker Desktop](https://www.docker.com/products/docker-desktop/) (Windows or Mac) or Docker Engine (Linux).

```bash
git clone https://github.com/ShivarajNKengannavar/Lakshya.git
cd Lakshya
cp .env.example .env          # Windows: copy .env.example .env
```

Open `.env` and fill in two things:

- `DB_PASSWORD`: any long random text.
- `LAKSHYA_ACCESS_TOKEN`: a random secret of 32+ characters. This is the key you'll type to unlock Lakshya. `.env.example` shows a command that makes one.

Then start it:

```bash
docker compose up -d
```

The first start takes a few minutes while it builds. Then open **http://localhost:8080** and enter your access key.

### First steps in the app

1. **Profile:** add your name, skills and target roles, and upload your résumé (PDF).
2. **Overview:** press **Find jobs now**. Matches appear in **Approvals**.
3. **Approve or skip** each match.

To have applications filled automatically, install the extension: see [extension/README.md](extension/README.md).

### Everyday commands

| What | Command |
|---|---|
| Stop | `docker compose down` (your data is kept) |
| Update to the latest version | `git pull` then `docker compose up -d --build` |
| See the logs | `docker compose logs -f app` |
| Back up your data | `docker compose exec db pg_dump -U lakshya lakshya > lakshya-backup.sql` |

Lakshya restarts by itself when Docker starts, so after the first setup it is always there at http://localhost:8080.

## Optional extras

[![Deploy to Render](https://render.com/images/deploy-to-render-button.svg)](https://render.com/deploy?repo=https://github.com/ShivarajNKengannavar/Lakshya)  
One click sets up Lakshya on Render's free plan. You only paste your database address and access key. Full guide: [docs/CLOUD.md](docs/CLOUD.md).

- **Keep it running with your computer off (free, no card):** put Lakshya on Render with a Neon database, and let GitHub Actions apply to approved jobs every 2 hours. See [docs/CLOUD.md](docs/CLOUD.md).
- **Google sign-in instead of an access key:** set `LAKSHYA_GOOGLE_CLIENT_ID` and `LAKSHYA_GOOGLE_OWNER_EMAIL` in `.env`, then run `docker compose up -d --build`. See [Google sign-in](docs/SELF-HOSTING.md#google-sign-in-single-owner-sso).
- **Android app:** see [android/README.md](android/README.md).
- **Local AI:** install Ollama, run `ollama pull qwen2.5:1.5b`, and Lakshya finds it automatically.
- **Phone access on your Wi-Fi:** see [Using Lakshya from your phone](docs/SELF-HOSTING.md#using-lakshya-from-your-phone-on-the-same-wi-fi).
- **Without Docker, Windows autostart, or cloud hosting:** see [docs/SELF-HOSTING.md](docs/SELF-HOSTING.md).

## How it is built

- **Backend:** Java 21 and Spring Boot 4, with PostgreSQL and Flyway migrations. It also serves the website.
- **Website:** React 19, TypeScript and Vite.
- **Extension:** Chrome Manifest V3.
- **Login:** single owner. Each copy of Lakshya belongs to one person, who signs in with an access key or one Google account. Phones and extensions get their own revocable device keys.

```
backend/     Spring Boot API, database migrations, Windows autostart scripts
frontend/    React website (served by the backend in production)
extension/   Chrome/Edge extension: fill and auto-apply
android/     Android companion app (Kotlin, Jetpack Compose)
docs/        self-hosting guide, brand guide, screenshots
```

## Contributing

Bug reports, ideas and pull requests are welcome. Please read [CONTRIBUTING.md](CONTRIBUTING.md) first. To report a security problem, follow [SECURITY.md](SECURITY.md) instead of opening a public issue.

## Licence

Lakshya is free software under the [GNU Affero General Public License v3.0](LICENSE). You may use, change and share it. If you run a changed version as a service for other people, you must share your changes under the same licence.

The Lakshya name and logo are not covered by that licence. If you publish a changed version, give it a different name and logo. Bundled third-party files keep their own licences: see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
