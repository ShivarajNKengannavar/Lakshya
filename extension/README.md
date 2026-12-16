# JobPilot AI — Assisted Apply (Chrome/Edge MV3)

A local, **user-triggered** helper for official Greenhouse / Lever job application forms.

## Safety guarantees

- Never visits or submits an application autonomously.
- No scripted clicks on Submit, Next, CAPTCHA, consent or screening answers.
- Does not overwrite any pre-filled inputs.
- Restricts use to exact supported hosts.
- Reads only name, email, phone and location from the local JobPilot profile, after the user presses Fill.
- Does not fill or answer immigration, demographic, compensation, experience, assessment, or free-text questions.
- Does not mark an application submitted; the user remains responsible for verifying any submission and logging it in JobPilot.

## Install in Chrome or Edge

Use developer extension loading of this folder, **only after reviewing its source code**. The local Spring Boot API must be running on `127.0.0.1:8080`; this extension needs no third-party API key.

The extension works with simple provider forms. Forms inside cross-origin iframes and unusual custom widgets are not handled; unrecognized fields are left empty. Always review the resulting application before any manual submission.

This is **assisted filling**, not hands-off auto-apply. The application website may change its markup at any time.
