# JobPilot AI — Assisted Apply (Chrome/Edge MV3)

A **user-triggered** helper for official Greenhouse / Lever job application forms.

## Safety guarantees

- Never visits or submits an application autonomously.
- No scripted clicks on Submit, Next, CAPTCHA, consent or screening answers.
- Does not overwrite any pre-filled inputs.
- Restricts use to exact supported hosts.
- Reads only name, email, phone and location from your JobPilot profile, after the user presses Fill.
- Does not fill or answer immigration, demographic, compensation, experience, assessment, or free-text questions.
- Does not mark an application submitted; the user remains responsible for verifying any submission and logging it in JobPilot.

## Install in Chrome or Edge

Use developer extension loading of this folder, **only after reviewing its source code**.

## Connect it to JobPilot

1. On the backend, set `JOBPILOT_EXTENSION_KEY` to a random secret of 32+ characters. Keep it separate from the access token, the cron secret and Google sign-in. On Render, add it as a secret environment variable.
2. In the popup, enter the backend URL and that key:
   - Local: `http://127.0.0.1:8080`.
   - Deployed: your HTTPS Render URL.
3. The first time you press **Fill** for a new backend, Chrome asks permission to reach that origin. HTTPS is required for anything other than `127.0.0.1`/`localhost`.

How it works:
- The extension calls `GET /api/extension/profile`. That read-only endpoint returns only name, email, phone and location, and works in both Google sign-in and access-key modes.
- The backend URL is remembered. The key is held in session storage and cleared when the browser closes.
- A sleeping free Render service can take up to a minute to wake. If the first attempt times out, try again.

The extension works with simple provider forms. Forms inside cross-origin iframes and unusual custom widgets are not handled; unrecognized fields are left empty. Always review the resulting application before any manual submission.

This is **assisted filling**, not hands-off auto-apply. The application website may change its markup at any time.

## Auto-apply (approved jobs, Greenhouse and Lever)

1. In JobPilot, upload your resume PDF (Profile) and fill in the Answer bank.
2. In JobPilot Settings, Connected devices, create a key of type "Browser extension".
3. In this popup, paste the key under "Auto-apply on this computer", tick "Run auto-apply while Chrome is open" and press Save.
4. Choose the mode on the JobPilot Approvals page:
   - Practice (default): every approved job's form is filled in a background tab and left for you to check and submit.
   - Auto-submit: the form is submitted only when nothing needs you; the employer's confirmation is saved as proof.

The extension checks every 2 minutes while Chrome is open. It never answers demographic or consent questions, never guesses dropdowns or yes/no questions, never solves CAPTCHAs, and once Submit has been pressed it never retries on its own. Anything it cannot answer becomes a "Needs you" notification listing the questions.

