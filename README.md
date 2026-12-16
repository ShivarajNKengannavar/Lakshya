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
