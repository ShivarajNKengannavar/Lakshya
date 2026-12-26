# Run Lakshya in the cloud for free (no card needed)

With this setup Lakshya keeps working when your computer is off. You can approve jobs from your phone anywhere, and approved jobs are applied to every 2 hours.

| Part | Free service | What it does |
|---|---|---|
| Website and backend | [Render](https://render.com) | Lakshya at an `https://…onrender.com` address |
| Database | [Neon](https://neon.tech) | Keeps your data (1 GB free) |
| Auto-apply | GitHub Actions in your copy of this repository | Every 2 hours, a browser fills and submits approved applications |
| Backup | GitHub Actions | An encrypted copy of your database every week |

It takes about 15 minutes. You need a GitHub account with your own copy of this repository: press **Fork** on GitHub.

## What to expect

- **Slow first load:** Render's free plan sleeps after 15 minutes without visits. The next visit wakes it in about a minute.
- **Applications go out in batches:** an approved job is applied to at the next run, within about 2 hours.
- **CAPTCHAs:** some forms show a CAPTCHA, and cloud computers get them more often than home computers do. Lakshya never tries to get around them. The job becomes **Needs you** on your phone, and you tap **Open job** to finish it yourself.
- **Public logs:** if your repository is public, anyone can read its Actions logs. The worker only prints counts, such as "Applied: 1. Needs you: 1". Your keys stay in GitHub's encrypted secrets.
- **Practice mode in the cloud** fills the form to check it would work, then closes it without submitting. Switch to **Auto-submit** when you are happy.

## Step 1: Create the database (Neon)

1. Go to [neon.tech](https://neon.tech) and sign up with GitHub. No card is needed.
2. Create a project:
   - Name: `lakshya`
   - Postgres version: the default (Lakshya works with 17 or 18)
   - Region: the one closest to you, for example **AWS Asia Pacific (Singapore)**
3. On the project dashboard, press **Connect**.
4. Turn **Connection pooling off**. Lakshya's database migrations need a direct connection.
5. Copy the connection string. It looks like this:

   ```
   postgresql://neondb_owner:AbC123xyz@ep-cool-name-123456.ap-southeast-1.aws.neon.tech/neondb?sslmode=require
   ```

You will paste this whole string into Render in the next step. Remove `-pooler` from the address if it is there.

Keep the whole string too: the weekly backup uses it.

## Step 2: Put Lakshya online (Render)

**Shortcut:** [![Deploy to Render](https://render.com/images/deploy-to-render-button.svg)](https://render.com/deploy?repo=https://github.com/ShivarajNKengannavar/Lakshya)  
This opens Render with Lakshya's settings already filled in. Sign in with GitHub, paste the values from the table below, and press **Apply**. (To use cloud auto-apply in step 3, also fork the repository and point Render at your fork.)

Or set it up by hand:

1. Go to [render.com](https://render.com) and sign up with GitHub. If Render asks for a card, stop here: the free plan should not need one.
2. Press **New**, then **Blueprint**, and choose your copy of this repository. Render reads `render.yaml` and creates a service called `lakshya`.
3. Render asks for the values marked "sync: false". Fill in these:

| Name | Value |
|---|---|
| `JDBC_DATABASE_URL` | The whole Neon connection string from step 1, exactly as Neon shows it (it starts with `postgresql://`). Lakshya reads the username and password from it. |
| `DB_USERNAME`, `DB_PASSWORD` | Leave empty. (Only needed if you write the address in the `jdbc:postgresql://host/database` form instead.) |
| `LAKSHYA_ACCESS_TOKEN` | A random secret, 32 or more characters. This is the key you type to unlock Lakshya. `.env.example` shows a command that makes one. |

Leave the others empty for now. `LAKSHYA_GOOGLE_CLIENT_ID` and `LAKSHYA_GOOGLE_OWNER_EMAIL` are only needed for Google sign-in (see below).

4. Press **Apply**. The first build takes about 10 minutes.
5. Open the address Render shows, such as `https://lakshya-abcd.onrender.com`, and unlock it with your access key.
6. Set up your **Profile**: details, skills, target roles and résumé, as in the main README.

**Google sign-in (optional):**
1. In your Google OAuth client, add your Render address (for example `https://lakshya-abcd.onrender.com`) to **Authorized JavaScript origins**.
2. In Render, set `LAKSHYA_GOOGLE_CLIENT_ID` and `LAKSHYA_GOOGLE_OWNER_EMAIL`.
3. Press **Manual Deploy**, then **Clear build cache & deploy**.

Render passes `LAKSHYA_GOOGLE_CLIENT_ID` into the website build automatically. If the sign-in screen still asks for an access key after a deploy, add a second variable named `VITE_GOOGLE_CLIENT_ID` with the same value and deploy again.

## Step 3: Turn on cloud auto-apply (GitHub Actions)

1. In Lakshya, open **Settings**, then **Connected devices**, and create a key:
   - Name: `Cloud worker`
   - Type: **Browser extension**

   Copy the key (it starts with `lkd_`). It is shown only once.
2. On GitHub, open your copy of the repository and go to **Settings**, then **Secrets and variables**, then **Actions**, then **New repository secret**. Add:

| Secret name | Value |
|---|---|
| `LAKSHYA_BACKEND_URL` | Your Render address, for example `https://lakshya-abcd.onrender.com` (no slash at the end) |
| `LAKSHYA_WORKER_KEY` | The `lkd_…` key from step 1 |

3. Open the **Actions** tab. If GitHub asks, press **I understand my workflows, go ahead and enable them**.
4. Open **Cloud auto-apply** and press **Run workflow** to try it now. The log ends with a line like `Done. Jobs handled: 1. Applied: 0. Practice fills: 1. Needs you: 0.`

From now on it runs every 2 hours by itself. Choose **Practice** or **Auto-submit** on the Approvals page or in the phone app.

**Apply within seconds instead of every 2 hours (optional):** run the worker in watch mode on any computer that stays on
(your laptop while it is open, or an always-on machine). It waits for Lakshya to say a job is ready, so a job you approve
is picked up within a second, and it costs no database work while nothing happens. The GitHub workflow keeps running as
a backup.

```bash
cd scripts/autoapply-worker
npm ci
# macOS/Linux
LAKSHYA_BACKEND_URL=https://lakshya-abcd.onrender.com LAKSHYA_WORKER_KEY=lkd_... npm run watch
# Windows PowerShell
$env:LAKSHYA_BACKEND_URL="https://lakshya-abcd.onrender.com"; $env:LAKSHYA_WORKER_KEY="lkd_..."; npm run watch
```

It uses Google Chrome if you set `CHROME_PATH` to it (for example `C:\Program Files\Google\Chrome\Application\chrome.exe`),
or a Chromium installed with `npx playwright-core install chromium`. It keeps going through network drops and Lakshya
restarts; press Ctrl+C once to stop after the current job. Use a separate "Browser extension" key for each computer, so you
can revoke one without the others. To run several workers (Docker Compose, Kubernetes with autoscaling), see
[QUEUE.md](QUEUE.md) and [k8s/README.md](../k8s/README.md).

**Daily job discovery (optional but recommended):** this wakes Lakshya once a day to look for new jobs, even if you don't open it.
1. In Render, set `LAKSHYA_CRON_SECRET` to another random secret of 32 or more characters.
2. Add the same value as a GitHub secret named `LAKSHYA_CRON_SECRET`.
3. Add the GitHub secret `LAKSHYA_BACKEND_URL`, if you haven't already.

## Step 4: Weekly encrypted backup (recommended)

Add two more GitHub secrets:

| Secret name | Value |
|---|---|
| `LAKSHYA_BACKUP_DATABASE_URL` | The whole Neon connection string from step 1 (it starts with `postgresql://`) |
| `LAKSHYA_BACKUP_PASSPHRASE` | A long passphrase that you **write down somewhere safe**. Without it, the backups cannot be opened. |

Every Sunday, **Weekly database backup** saves `lakshya-backup.dump.gpg` as a download on that run's page, kept for 30 days. It is encrypted with AES-256 using your passphrase.

**To restore a backup**, download it and run:

```bash
gpg --decrypt lakshya-backup.dump.gpg > lakshya.dump
pg_restore --no-owner --clean --if-exists -d "postgresql://…your database…" lakshya.dump
```

## Step 5: Connect the phone app

1. In Lakshya, open **Settings**, then **Connected devices**, and create a key of type **Phone app**.
2. In the app, enter your Render address and paste the key.

The app checks for new alerts about once an hour.

## Step 6 (optional): AI match assessments with Groq

A free cloud server is too small to run Ollama, so the cloud copy uses a free hosted model instead.

1. Create a free account at console.groq.com and make an API key (API Keys, Create API Key). Keep it private.
2. In Render, open your Lakshya service, Environment, and set:

   | Key | Value |
   |---|---|
   | `LAKSHYA_AI_BASE_URL` | `https://api.groq.com/openai/v1` |
   | `LAKSHYA_AI_API_KEY` | your Groq key (starts with `gsk_`) |
   | `LAKSHYA_AI_MODEL` | `openai/gpt-oss-120b` (or `openai/gpt-oss-20b`, faster with a higher free limit) |

3. Save. After the redeploy, Settings shows "AI (Groq)" as connected.

Any address ending in `/v1` is treated as OpenAI-compatible, so Google Gemini and OpenRouter work the same way.
For each assessment, your profile, résumé text and the job description are sent to the provider.

## Staying within the free limits

The settings in `render.yaml` keep the free Neon database under its 100 compute hours a month:

- new jobs are checked against your profile every 30 minutes while Lakshya is awake;
- the database connection is released quickly so the database can sleep;
- old listings that you never saved or applied to are deleted after 60 days (`LAKSHYA_KEEP_LISTINGS_DAYS`).

If Neon's usage page shows you are close to the limit, raise `LAKSHYA_SHORTLIST_SCAN_MINUTES` in Render to `60`. Your data is never deleted by these limits: when the hours run out, the database simply waits until next month.
