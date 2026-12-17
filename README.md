# JobPilot AI

Local-first, single-user career intelligence workspace. Java 21 Spring Boot + PostgreSQL backend; React 19 + TypeScript + Vite frontend; optional Ollama / Qwen 2.5 1.5B.

## Features

- Cobalt-and-acid responsive UI; persistent dark/light themes and keyboard navigation.
- Candidate profile and text-extracted PDF resume stored locally in PostgreSQL.
- Automatic remote-job discovery through the Himalayas public API, plus optional Greenhouse and Lever boards, with deduplication.
- Search and bookmark jobs.
- Optional Ollama-based qualitative job matching using only user-provided evidence.
- Draft and manually track applications with submission confirmation references.
- Optional user-triggered Chrome/Edge extension in `extension/` to fill known personal fields on supported provider pages (never submits).
- Health endpoints and periodic job source synchronization.

## What JobPilot does NOT do

It can fill known personal fields using the optional extension, but does not automatically submit third-party applications, bypass CAPTCHAs, answer screening assessments, fabricate ATS scores, or verify self-reported submissions. No provider account automation is connected yet. Application status `SUBMITTED_SELF_REPORTED` requires a reference entered by the user, and is never an automated claim.

## Requirements

Java 21, PostgreSQL 17+, Node.js 24+, a local database `jobpilot_db` owned by `jobpilot_user`, and optional Ollama model `qwen2.5:1.5b`.

## Run locally

Set environment variable `JOBPILOT_DB_PASSWORD` to the local database password in the *same terminal* running Spring Boot. Never commit credentials.

Backend (Windows PowerShell):

```powershell
cd backend
$env:JOBPILOT_DB_PASSWORD = (Get-Credential -UserName jobpilot_user).GetNetworkCredential().Password
.\mvnw.cmd spring-boot:run
```

Frontend (separate terminal):

```powershell
cd frontend
npm ci
npm run dev
```

Open http://127.0.0.1:5173 . Vite proxies `/api` and `/actuator` to `127.0.0.1:8080`.

To discover jobs, open Discover and click Find jobs automatically, or allow the scheduled backend refresh to run. No company slugs are required. Additional Greenhouse / Lever boards can optionally be configured in Settings. An invalid board may report HTTP 404. Company slugs are chosen by the user; no imaginary jobs or providers are prepopulated.

## API

- `GET /api/system/status` — backend/database health
- `GET/PUT /api/profile` — single local profile
- `POST /api/profile/resume` — text-based PDF upload; `DELETE` removes stored resume text
- `GET/POST /api/sources`, `DELETE /api/sources/{id}` — managed boards
- `POST /api/sources/sync`, `POST /api/sources/{id}/sync` — refresh providers
- `GET /api/jobs?q=&saved=`, `PUT /api/jobs/{id}/saved`
- `GET/POST/PUT /api/applications...` — application records
- `GET /api/stats` — actual persisted counts
- `GET /api/ai/health`, `POST /api/ai/match/{id}`

## Security and limitations

**Development-only local app.** No user authentication, authorization, rate limits or multiuser separation. Spring Boot binds to `127.0.0.1` and the database remains local. Do not expose the backend publicly or deploy it as a shared hosted service in this form. Resume text is stored in your local database, not encrypted at rest by the app. The model's qualitative assessment may be inaccurate; review job descriptions yourself.

CI checks frontend lint/build and backend tests with a disposable PostgreSQL service. See `.github/workflows/ci.yml`.

## Stack

Spring Boot 4, Hibernate/JPA, PostgreSQL, PDFBox, React, Vite, TypeScript, Framer Motion, Lucide, Ollama.

## Automatic discovery and provider attribution

The built-in no-link remote-job feed uses the [Himalayas public API](https://himalayas.app/api). Displayed Himalayas jobs are attributed and link to the original provider, while Apply uses the provider's canonical `applicationLink`. It is remote-focused; not every opening is open to candidates in India, so check each listing's location restrictions and eligibility. The source has rate limits; requests are throttled and cached. This does not constitute auto-application or scraping LinkedIn/Naukri/Indeed.

### Applicant suitability

The automatic Himalayas search currently scopes results to `country=IN` and excludes listings marked exclusively as mid/senior/managerial or above. This is a heuristic for a fresher based in India, not an eligibility guarantee. The API applies location restrictions; always verify the original job posting. Results are not scraped from LinkedIn, Naukri or Indeed, and automatic submission is not implemented.

## Cloud-ready single-user deployment (free-first)

**Status:** Source configuration and the PWA are committed. The application is **not yet deployed**. A live URL requires the owner's Cloudflare, Render and hosted PostgreSQL projects. Hosting credentials must never be committed to GitHub. **JobPilot is a private, single-owner prototype, not a multi-user service.**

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

Optional:
- `JOBPILOT_AI_BASE_URL`: URL of a compatible, secured Ollama server; defaults to local Ollama and will not work on Render without a hosted inference service. **Do not expose an unsecured Ollama server on the public internet.**
- `JOBPILOT_AI_MODEL`: Ollama model identifier.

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
