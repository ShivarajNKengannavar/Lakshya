# JobPilot AI

Local-first, single-user career intelligence workspace. Java 21 Spring Boot + PostgreSQL backend; React 19 + TypeScript + Vite frontend; optional Ollama / Qwen 2.5 1.5B.

## Features

- Cobalt-and-acid responsive UI; persistent dark/light themes and keyboard navigation.
- Candidate profile and text-extracted PDF resume stored locally in PostgreSQL.
- Greenhouse and Lever public company board discovery, deduplicated by provider/board/external job ID.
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

To discover jobs, open Settings and add a valid public Greenhouse / Lever board slug, then Sync. An invalid board may report HTTP 404. Company slugs are chosen by the user; no imaginary jobs or providers are prepopulated.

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
