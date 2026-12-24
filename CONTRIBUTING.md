# Contributing to Lakshya

Thanks for helping. Bug reports, ideas, docs fixes and code are all welcome.

## Before you start

- **Bugs and ideas:** open an issue using one of the templates. For a big change, open an issue first so we can agree on the approach before you write code.
- **Security problems:** do not open a public issue. Follow [SECURITY.md](SECURITY.md).

## What fits Lakshya

Lakshya is a single-owner tool that runs on the user's own machine. Contributions should keep these promises:

- **Nothing is applied for without the owner's approval.** Auto-apply only acts on approved jobs.
- **No guessing.** The filler never invents answers to demographic, consent, salary, visa or assessment questions.
- **No automation of sites that forbid it.** Pull requests that log in to or scrape LinkedIn, Naukri, Indeed, Glassdoor and similar sites will not be merged. New application sites must be public applicant forms, like Greenhouse and Lever.
- **Private by default.** No telemetry, no third-party calls with personal data, and personal data stays in the owner's database.

## Development setup

You need Java 21, Node.js 24 and Docker.

```bash
# database for development and tests (port 55432)
docker run -d --name lakshya-dev-db -e POSTGRES_DB=lakshya -e POSTGRES_USER=lakshya -e POSTGRES_PASSWORD=dev -p 55432:5432 postgres:17

# backend on http://localhost:8080
cd backend
JDBC_DATABASE_URL=jdbc:postgresql://127.0.0.1:55432/lakshya DB_USERNAME=lakshya DB_PASSWORD=dev \
LAKSHYA_ACCESS_TOKEN=dev-access-token-at-least-32-characters ./mvnw spring-boot:run

# website with live reload on http://localhost:5173
cd frontend && npm ci && npm run dev
```

On Windows PowerShell, set the variables with `$env:NAME = "value"` first.

## Checks before a pull request

```bash
cd backend && ./mvnw test          # needs the database above (same variables as spring-boot:run)
cd frontend && npm run lint && npm run build
```

If Java reports your time zone as `Asia/Calcutta` and PostgreSQL refuses it, add `JAVA_TOOL_OPTIONS=-Duser.timezone=UTC`.

## Guidelines

- Keep pull requests small and focused, with a clear description of what changed and why.
- Add or update tests for behaviour changes.
- Database changes go in a new Flyway migration (`backend/src/main/resources/db/migration`). Never edit a migration that has already been released.
- Write user-facing text in plain, simple English.
- By contributing, you agree that your contribution is licensed under the [AGPL-3.0](LICENSE).
