# Security policy

Lakshya handles résumés, contact details and job applications, so security reports are taken seriously.

## Reporting a problem

Please **do not open a public issue** for a security problem. Use GitHub's private reporting instead: open the repository's **Security** tab and choose **Report a vulnerability**.

Include what you found, how to reproduce it, and what an attacker could do with it. You should get a reply within a week.

## Supported versions

Only the latest version on the `main` branch gets security fixes.

## How Lakshya is meant to be run

- Each copy belongs to **one owner**. It is not designed for several users on one copy.
- By default it only accepts connections from the computer it runs on. If you expose it to a network or the internet, use HTTPS and a strong access key or Google sign-in.
- Keep `.env` private. It holds your database password and access key.
- Device keys (for the extension and phone) can be revoked in **Settings, Connected devices**. Lakshya stores only a fingerprint of each key.
