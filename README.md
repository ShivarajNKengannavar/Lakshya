# Lakshya

<img src="frontend/public/lakshya-logo-on-light.svg" alt="Lakshya" height="56">

**Only the jobs that fit you.** (Formerly JobPilot AI.)

Local-first, single-user career intelligence workspace. Java 21 Spring Boot + PostgreSQL backend; React 19 + TypeScript + Vite frontend; optional Ollama / Qwen 2.5 1.5B.

## Brand and intro

- Logo files, colours and rules: `docs/BRAND.md`. Web icons live in `frontend/public/`; the React mark is `frontend/src/components/LakshyaLogo.tsx`.
- The first time you open the website it plays the full intro film. After that, each new browser tab gets a 2-second version (the arrow hits, the logo appears). It never plays with reduced motion, and you can skip it with the button, Esc or Enter. Watch the full film any time at `/intro.html`.
- The intro font (Unbounded, OFL) and GSAP are served by Lakshya itself, so the intro starts instantly and works offline.
- Internal names keep the old spelling so existing setups keep working: the `com.jobpilot` package, `JOBPILOT_*` settings, the `jobpilot_db` database, `jpd_` device keys and the `X-JobPilot-*` headers.

## Features

- Cobalt-and-acid responsive UI; persistent dark/light themes and keyboard navigation.
- Candidate profile and text-extracted PDF resume stored locally in PostgreSQL.
- Automatic remote-job discovery through the Himalayas public API, plus optional Greenhouse and Lever boards, with deduplication.
- Search and bookmark jobs.
- Optional Ollama-based qualitative job matching using only user-provided evidence.
- Draft and manually track applications with submission confirmation references.
- Optional user-triggered Chrome/Edge extension in `extension/` to fill known personal fields on supported provider pages (never submits). Works with a local or deployed backend, in either auth mode, using its own read-only key.
- Health endpoints and periodic job source synchronization.

## What Lakshya does NOT do

It can fill known personal fields using the optional extension, but does not automatically submit third-party applications, bypass CAPTCHAs, answer screening assessments, fabricate ATS scores, or verify self-reported submissions. No provider account automation is connected yet. Application status `SUBMITTED_SELF_REPORTED` requires a reference entered by the user, and is never an automated claim.

## Requirements

Java 21, PostgreSQL 17+, Node.js 24+, a local database `jobpilot_db` owned by `jobpilot_user`, and optional Ollama model `qwen2.5:1.5b`.

## Run locally

Backend settings live in `backend/.env.local.ps1`. It's git-ignored, so never commit it. Create it with whichever sign-in you use:

```powershell
# backend/.env.local.ps1
$env:JOBPILOT_GOOGLE_CLIENT_ID   = "xxxx.apps.googleusercontent.com"   # Google sign-in (recommended)
$env:JOBPILOT_GOOGLE_OWNER_EMAIL = "you@gmail.com"
# $env:JOBPILOT_ACCESS_TOKEN     = "<random 32+ chars>"                 # or: access-key sign-in instead of Google
# $env:JOBPILOT_EXTENSION_KEY    = "<random 32+ chars>"                 # only if you use the browser extension
# $env:JOBPILOT_DB_PASSWORD      = "..."                                # optional; otherwise you are asked at start
```

Then start the backend with one command. It loads that file, asks for the database password if it isn't set, and says which sign-in mode is active:

```powershell
.\backend\start-backend.ps1
```

### Run automatically at Windows logon

Run `backend/install-autostart.ps1` once (add `-DryRun` to preview). It:

- saves your database password, encrypted with Windows DPAPI so only your Windows account can read it
- builds the website and the backend
- registers a hidden "Lakshya Backend" task that starts at logon and restarts if it stops
- optionally starts Chrome without a window at logon, so extension auto-apply keeps running

After that, Lakshya runs by itself at http://localhost:8080. The backend serves the website, so `npm run dev` is only needed for live editing.

- Logs: `backend/logs/backend.log`.
- After pulling code changes, run the installer again to rebuild.
- Undo with `backend/uninstall-autostart.ps1`.
- For Google sign-in, add `http://localhost:8080` to the OAuth client's Authorized JavaScript origins.

Manual alternative (Windows PowerShell), using access-key sign-in:

```powershell
cd backend
$env:JOBPILOT_DB_PASSWORD = (Get-Credential -UserName jobpilot_user).GetNetworkCredential().Password
$env:JOBPILOT_ACCESS_TOKEN = -join ((48..57)+(97..122) | Get-Random -Count 48 | ForEach-Object {[char]$_})
$env:JOBPILOT_ACCESS_TOKEN   # copy this for the unlock screen
.\mvnw.cmd spring-boot:run
```

Frontend (separate terminal):

```powershell
cd frontend
npm ci
npm run dev
```

For Google sign-in, also create `frontend/.env.local` (git-ignored) containing `VITE_GOOGLE_CLIENT_ID=<the same client ID>`, and restart `npm run dev`.

Open http://localhost:5173 . Vite proxies `/api` and `/actuator` to `127.0.0.1:8080`. With Google sign-in enabled, the app switches `127.0.0.1` to `localhost` automatically, because Google doesn't accept IP addresses as sign-in origins.

To discover jobs, open Discover and click Find jobs automatically, or allow the scheduled backend refresh to run. No company slugs are required. Additional Greenhouse / Lever boards can optionally be configured in Settings. An invalid board may report HTTP 404. Company slugs are chosen by the user; no imaginary jobs or providers are prepopulated.

## API

- `GET /api/system/status` — backend/database health
- `GET/PUT /api/profile` — single local profile
- `POST /api/profile/resume` — text-based PDF upload; `DELETE` removes stored resume text
- `GET/POST /api/sources`, `DELETE /api/sources/{id}` — managed boards
- `POST /api/sources/sync`, `POST /api/sources/{id}/sync` — refresh providers
- `GET /api/jobs?q=&saved=&limit=`: job summaries with a ~200-character snippet. Search, filtering and ordering run in PostgreSQL. `limit` defaults to 500, maximum 1000.
- `GET /api/jobs/{id}`: the full listing, including its description. `PUT /api/jobs/{id}/saved` bookmarks it.
- `GET/POST/PUT /api/applications...` — application records
- `GET /api/stats` — actual persisted counts
- `GET /api/ai/health`, `POST /api/ai/match/{id}`
- `GET /api/auto-discovery/status`, `POST /api/auto-discovery/refresh`: Himalayas feed. Runs at most once per 23 hours for the same target roles, and runs again immediately if the roles change. The last run is stored in the database, so it survives restarts. A throttled call returns `skipped: true` rather than an error.
- `POST /api/cron/discover`: scheduler trigger (cron secret)
- `GET /api/extension/profile`: Assisted Apply extension (extension key)

## Security and limitations

Lakshya is a **private, single-owner app**, not a multi-user service. There is one profile and no per-user data separation.

- **Every `/api/**` route requires authentication**, and fails closed (HTTP 503) if the server is not configured:
  - **Google sign-in mode** (when `JOBPILOT_GOOGLE_CLIENT_ID` is set): the backend verifies the Google ID token's signature, audience, issuer and expiry, and admits only the verified `JOBPILOT_GOOGLE_OWNER_EMAIL`. Recommended for any deployment.
  - **Access-key mode** (otherwise): `Authorization: Bearer <JOBPILOT_ACCESS_TOKEN>`, at least 32 characters, compared in constant time. Intended for local development.
- **Two machine endpoints have their own separate secrets** and never accept browser credentials:
  - `POST /api/cron/discover` checks `X-JobPilot-Cron-Key` against `JOBPILOT_CRON_SECRET`.
  - `GET /api/extension/profile` checks `X-JobPilot-Extension-Key` against `JOBPILOT_EXTENSION_KEY`, and returns only name, email, phone and location.
- **Network binding:** the backend binds to `127.0.0.1` by default. Deployments set `JOBPILOT_BIND_ADDRESS=0.0.0.0` (see `render.yaml`). CORS only allows the origins listed in `JOBPILOT_ALLOWED_ORIGINS`, plus browser-extension origins on the extension endpoint alone.
- **No rate limiting.** Use long random secrets, and don't share the deployed URL more widely than you need to.
- **Resume text is stored in PostgreSQL without app-level encryption.** Use a database provider with encryption at rest and TLS (`sslmode=require`).
- **Flyway owns the schema.** Migrations live in `backend/src/main/resources/db/migration`, and Hibernate only validates against them (`ddl-auto=validate`). Databases created by earlier versions adopt Flyway automatically on first start, with no data changes. Keep backups of a hosted database anyway.
- **AI assessments may be inaccurate.** They come from a small local model; always read the job description yourself.

CI checks frontend lint/build and backend tests with a disposable PostgreSQL service. See `.github/workflows/ci.yml`.

## Stack

Spring Boot 4, Hibernate/JPA, PostgreSQL, PDFBox, React, Vite, TypeScript, Framer Motion, Lucide, Ollama.

## Automatic discovery and provider attribution

The built-in no-link remote-job feed uses the [Himalayas public API](https://himalayas.app/api). Displayed Himalayas jobs are attributed and link to the original provider, while Apply uses the provider's canonical `applicationLink`. It is remote-focused; not every opening is open to candidates in India, so check each listing's location restrictions and eligibility. The source has rate limits; requests are throttled and cached. This does not constitute auto-application or scraping LinkedIn/Naukri/Indeed.

### Applicant suitability

Automatic discovery uses three Profile settings:

- **Target roles:** up to three are searched. Discovery doesn't run until you set at least one; there are no built-in defaults.
- **Discovery country:** a two-letter code, `IN` by default. Leave it blank for worldwide remote roles.
- **Experience level:** `ENTRY` (default), `MID`, `SENIOR` or `ANY`. Listings tagged with a different seniority are skipped; untagged listings are kept.

Changing any of these triggers a fresh search straight away instead of waiting for the daily limit. The level filter is a heuristic, not an eligibility guarantee: always check the original posting. Results are not scraped from LinkedIn, Naukri or Indeed, and nothing is submitted automatically.

## Cloud-ready single-user deployment (free-first)

**Status:** Source configuration and the PWA are committed. The application is **not yet deployed**. A live URL requires the owner's Cloudflare, Render and hosted PostgreSQL projects. Hosting credentials must never be committed to GitHub. **Lakshya is a private, single-owner prototype, not a multi-user service.**

### 1. Database — managed PostgreSQL

Create a hosted PostgreSQL database (for example, Supabase). In Supabase, open **Connect → Session pooler** and use the pooler hostname and port with the database name to assemble a JDBC URL:

`jdbc:postgresql://<pooler-host>:5432/postgres?sslmode=require`

Render needs `JDBC_DATABASE_URL`, `DB_USERNAME` (the **exact** pooler database username) and `DB_PASSWORD`. Use those values as **secret environment variables**, not in this repository. Note that some managed Postgres services pause idle free projects. Keep backups of original local records; moving to cloud does not automatically copy your local database.

### 2. API — Render

Create a Render Blueprint from this repository's `render.yaml` or create a Docker web service using `backend/` as the root directory. The blueprint sets `JOBPILOT_BIND_ADDRESS=0.0.0.0` and leaves connection and access values for the owner.

Required secrets/settings:
- `JDBC_DATABASE_URL`, `DB_USERNAME`, `DB_PASSWORD`: hosted Postgres JDBC connection.
- `JOBPILOT_ACCESS_TOKEN`: **random, unique, long secret** (at least 32 random bytes; do not reuse passwords). Never store it in Vite/Cloudflare environment variables.
- `JOBPILOT_ALLOWED_ORIGINS`: exact HTTPS frontend origin, e.g. `https://your-project.pages.dev` (without slash).
- `JOBPILOT_EXTENSION_KEY` (optional): a separate random secret of 32+ characters. Set it only if you use the Assisted Apply extension; enter the same value in the extension popup.

Optional:
- `JOBPILOT_AI_BASE_URL`: URL of a compatible, secured Ollama server; defaults to local Ollama and will not work on Render without a hosted inference service. **Do not expose an unsecured Ollama server on the public internet.**
- `JOBPILOT_AI_MODEL`: Ollama model identifier.
- `JOBPILOT_AI_TIMEOUT_SECONDS`: how long to wait for one AI assessment (default 180, allowed 10–900). Small local models on modest hardware can take a minute or more. Health checks always use a 5-second limit.
- `JOBPILOT_AI_API_KEY`: sent as `Authorization: Bearer …` to the AI endpoint. Use it when the hosted Ollama sits behind an authenticating proxy. When the AI endpoint is unreachable, the UI disables "Analyze with AI" and explains which setting to fix.

API requests to `/api/**` require `Authorization: Bearer <JOBPILOT_ACCESS_TOKEN>`. Missing server token fails closed with HTTP 503. Invalid token returns HTTP 401. `/actuator/health` is public for hosting health checks. The site is **single-user**; do not share the access token or give unknown users access. For future multi-user functionality, replace this with per-user accounts/OIDC and strictly tenant-isolated database queries.

### 3. Frontend — Cloudflare Pages

Connect this repo to a Cloudflare Pages project (GitHub authorization is required). Configure:
- Production branch: `main`
- Root directory: `frontend`
- Build command: `npm ci && npm run build`
- Output directory: `dist`
- Build environment variable `VITE_API_BASE_URL`: the public HTTPS URL of the Render API, e.g. `https://your-jobpilot-api.onrender.com` (no trailing slash).

The `VITE_API_BASE_URL` is public by design and **must not contain secrets**. The access token is entered only into the private unlock screen after deployment and stored in **sessionStorage**, not persisted as a permanent browser cookie or inserted in the bundle. Use HTTPS.

The PWA manifest and service worker are located in `frontend/public/`. Static shell assets may cache, but `/api/` calls and private API responses are **never cached by the service worker**. Android Chrome may offer **Install app** from the browser menu; this is still a web app, not yet a native APK.

### 4. Local development after adding access control

Start Spring Boot with its database password **and** `JOBPILOT_ACCESS_TOKEN` set in the backend terminal. Enter the same key when the local frontend displays its new unlock screen. Do not paste the access key into public chats, issues, screenshots, or source code. `VITE_API_BASE_URL` can be left unset locally because Vite proxies `/api` to the backend.

### Limitations of free-first hosting

A free Render web service can sleep while inactive; scheduled refresh in the Spring Boot process **will not run while sleeping**, so the setup is **not always-on automation**. A separate external scheduler/worker or always-on paid backend is required for a dependable daily refresh even when nobody opens the website. Cloud AI inference and automated job submissions are not included in the deployment. The current remote-job feed is not a general-purpose crawler. Verify hosting-provider policies and availability before deployment.

**Security checklist before any public launch:** set all required secrets; ensure the API cannot return a profile without the access key; verify CORS rejects foreign origins; verify PWA never caches private responses; confirm HTTPS for web/API/database; check database backups and no secret leakage in Git history.

## Google Sign-In (single-owner SSO)

Lakshya uses **Google Identity Services** with **server-side verification** in Spring Boot. When Google SSO is configured, it replaces the access-key screen. It is **not** Google Drive or Gmail access: only the `openid email` scopes are requested.

**How it works:**
1. **Account chooser:** the sign-in screen's own "Continue with Google" button uses Google's OAuth *token client*, which opens Google's account chooser in a popup. `prompt=select_account` is always sent, so another signed-in Google account is never used by accident.
2. **Token:** Google returns a short-lived access token, at most one hour.
3. **Verification:** for each new token, the backend asks Google's `tokeninfo` endpoint who it belongs to. It accepts the token only if it was issued to this client ID, for a verified email equal to `JOBPILOT_GOOGLE_OWNER_EMAIL`, and it hasn't expired. A verified token is cached in memory by its SHA-256 hash until it expires, so Google is called once per sign-in.
4. **ID tokens:** Google ID tokens (JWTs) are still accepted and verified locally (signature, issuer, audience, expiry).

1. In [Google Cloud Console](https://console.cloud.google.com/apis/credentials), configure the OAuth consent/branding screen and create an OAuth **Web application** client ID. Add the exact frontend origins under **Authorized JavaScript origins**: your deployed site, e.g. `https://your-site.pages.dev`, plus `http://localhost` and `http://localhost:5173` for local testing. Google rejects IP addresses such as `127.0.0.1` here. No redirect URI or client secret is needed. While the consent screen is in *Testing* mode, add the owner's Gmail under **Test users**. An `Error 400: origin_mismatch` page from Google means the page's origin is missing from this list. Changes can take 5–10 minutes to apply.
2. On **Cloudflare Pages build settings** set `VITE_GOOGLE_CLIENT_ID` to the **public** Web client ID (ending `.apps.googleusercontent.com`). Keep `VITE_API_BASE_URL` as the Render API HTTPS origin.
3. On **Render** set `JOBPILOT_GOOGLE_CLIENT_ID` to **the same client ID** and `JOBPILOT_GOOGLE_OWNER_EMAIL` to the exact Google account email allowed to enter. Its email-verified claim must be true. The API also validates Google's signature, issuer, expiration and audience. Never substitute a frontend-provided email for verification.
4. Once both sides are configured and deployed, sign in with **Continue with Google**. Google credentials are short-lived and kept in browser session storage, cleared on lock or authentication expiry. Sign-in must be repeated when tokens expire. This is a **private single-owner application**, NOT multi-user identity with row-level data access.

**Security warning:** Google mode is enabled on the backend whenever `JOBPILOT_GOOGLE_CLIENT_ID` is nonempty and only grants access to the configured owner email. Configure `JOBPILOT_GOOGLE_OWNER_EMAIL` alongside it or all API requests fail closed. A manual legacy access-key login remains available for local development when Google SSO is not configured; the cloud frontend should use Google SSO. Do **not** put a Google OAuth client secret in the frontend. The Web client ID is public, but owner email and all service keys belong in backend settings.

## Scheduled job discovery when Render sleeps

Render's **actual Cron Job service charges a minimum of $1/month per service** (see [official pricing](https://render.com/docs/cronjobs)). For the **free-first** option this repo adds `.github/workflows/discover.yml`, a daily GitHub Actions cron scheduled for **13:17 UTC / 18:47 IST**. It sends a POST to a protected server endpoint and may wake the Render free web service. GitHub schedules are best effort and can be delayed or skipped, and a sleeping Render backend can cold-start slowly.

Configuration:

- On **Render backend** set `JOBPILOT_CRON_SECRET` to a **different, strong random value of at least 32 characters**.
- In **GitHub repository → Settings → Secrets and variables → Actions**, create:
  - `JOBPILOT_BACKEND_URL`: full HTTPS origin of your deployed Render backend (no extra path).
  - `JOBPILOT_CRON_SECRET`: same machine-to-machine secret as Render, **not** the Google credential or user access key.
- Ensure repository GitHub Actions are enabled. Manually run **Actions → Daily Lakshya discovery → Run workflow** once to verify it. The workflow has **not been verified to run** in this repository.
- The endpoint `POST /api/cron/discover` enforces the independent cron secret in the `X-JobPilot-Cron-Key` header. Browser credentials cannot invoke it. The existing discovery service throttles repeated successful runs.

If you later choose a **paid Render Cron Job**, configure a native scheduled command equivalent to `scripts/trigger-discovery.sh` with the same URL/secret environment variables. Do **not** enable both schedules unless you want redundant executions. Avoid an unauthenticated URL ping or 24/7 keep-alive trick: those are not proper substitutes for a scheduled job and may run into free-plan limits.

The backend still relies on a running server or external scheduler. This is not automatic job application submission. Email notifications, hosted AI inference, and multi-account profiles are not yet implemented.

### Optional native Render cron blueprint

If you want the native Render Cron Job later and accept the additional paid service, `render-cron.optional.yaml` contains a **separate**, opt-in service definition that runs `scripts/trigger-discovery.mjs` once daily. It does **not** get created by the default `render.yaml` Blueprint. Configure its `JOBPILOT_BACKEND_URL` and `JOBPILOT_CRON_SECRET` as service secrets, and disable the GitHub Actions workflow to avoid double scheduling. Render bills native cron jobs a minimum of $1 per month, even if the job runs only briefly.
