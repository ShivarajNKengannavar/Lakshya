# Lakshya extension (Chrome and Edge)

Two features for official Greenhouse and Lever application forms:

- **Auto-apply** works only on jobs you approved in Lakshya. In Practice mode (the default) it fills the form and leaves it for you to check and submit. In Auto-submit mode it submits only when every required question has a known answer.
- **Fill** is a button you press yourself on an open form. It fills your name, email, phone and location, and never submits.

## Safety rules (both features)

- It works only on exact Greenhouse and Lever application sites, and only on jobs you approved.
- It never guesses. It skips demographic, consent and assessment questions, unknown dropdowns and yes/no questions, and leaves them for you.
- It never solves CAPTCHAs.
- Once Submit has been pressed, it never retries by itself, so you won't get duplicate applications.
- It doesn't overwrite fields that are already filled.
- Anything it cannot answer becomes a "Needs you" notification in Lakshya.

## Install in Chrome or Edge

Use developer extension loading of this folder, **only after reviewing its source code**.

## Connect it to Lakshya

1. On the backend, set `LAKSHYA_EXTENSION_KEY` to a random secret of 32+ characters. Keep it separate from the access token, the cron secret and Google sign-in. On Render, add it as a secret environment variable.
2. In the popup, enter the backend URL and that key:
   - Local: `http://127.0.0.1:8080`.
   - Deployed: your HTTPS Render URL.
3. The first time you press **Fill** for a new backend, Chrome asks permission to reach that origin. HTTPS is required for anything other than `127.0.0.1`/`localhost`.

How it works:
- The extension calls `GET /api/extension/profile`. That read-only endpoint returns only name, email, phone and location, and works in both Google sign-in and access-key modes.
- The backend URL is remembered. The key is held in session storage and cleared when the browser closes.
- A sleeping free Render service can take up to a minute to wake. If the first attempt times out, try again.

The extension works with simple provider forms. Forms inside cross-origin iframes and unusual custom widgets are not handled; unrecognized fields are left empty. Always review the resulting application before any manual submission.

Application websites can change their forms at any time, so always check a filled form before it is submitted.

## Auto-apply (approved jobs, Greenhouse and Lever)

1. In Lakshya, upload your resume PDF (Profile) and fill in the Answer bank.
2. In Lakshya Settings, Connected devices, create a key of type "Browser extension".
3. In this popup, paste the key under "Auto-apply on this computer", tick "Run auto-apply while Chrome is open" and press Save.
4. Choose the mode on the Lakshya Approvals page:
   - Practice (default): every approved job's form is filled in a background tab and left for you to check and submit.
   - Auto-submit: the form is submitted only when nothing needs you; the employer's confirmation is saved as proof.

The extension checks every 2 minutes while Chrome is open. It never answers demographic or consent questions, never guesses dropdowns or yes/no questions, never solves CAPTCHAs, and once Submit has been pressed it never retries on its own. Anything it cannot answer becomes a "Needs you" notification listing the questions.

