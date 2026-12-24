# Lakshya website

The public landing page for Lakshya: `index.html` plus its images, fonts and the intro film (`intro.html`). Plain static files: no build step, no external requests, no analytics.

Address: https://shivarajnkengannavar.github.io/Lakshya/

## Publish with GitHub Pages (after the repository is public)

GitHub Pages is free for public repositories. While the repository is private, the **Website (GitHub Pages)** workflow skips itself without failing.

1. Make the repository public.
2. On GitHub: **Settings → Pages → Build and deployment → Source: GitHub Actions**.
3. Open **Actions → Website (GitHub Pages) → Run workflow** (it also runs on every push that changes `site/`).
4. Open https://shivarajnkengannavar.github.io/Lakshya/.

## Alternative: Cloudflare Pages (works with a private repository)

1. Sign in at [dash.cloudflare.com](https://dash.cloudflare.com) (free, no card), then **Workers & Pages → Create → Pages → Connect to Git**.
2. Choose this repository. Build command: *(leave empty)*. Build output directory: `site`.
3. Deploy. The site gets an address like `https://lakshya.pages.dev`.
4. Change the address in `index.html` (canonical, `og:url`, `og:image`, `twitter:image`, the JSON-LD `url` and `image`), `robots.txt` and `sitemap.xml` to the new one.

## Get listed on Google

1. Open [Google Search Console](https://search.google.com/search-console), add a **URL prefix** property with the site address, and verify it. For GitHub Pages, choose **HTML tag**: Google gives you a `<meta name="google-site-verification" …>` line; add it to the `<head>` of `index.html`, push, then press Verify.
2. In Search Console, open **Sitemaps** and submit `sitemap.xml`.
3. Share the link (GitHub repository description and topics, LinkedIn, Reddit, dev.to, Product Hunt). Links from other sites help most.

## Editing

- Text and layout: `index.html` (styles are inside it). Keep one `<h1>` and keep the FAQ answers in the JSON-LD block the same as the visible FAQ.
- Screenshots: `img/*.webp`. Keep the `width` and `height` attributes in `index.html` equal to the real image size.
- Share image: `og.png`, 1200×630.
- The intro film is a copy of `frontend/public/intro.html` with relative paths. When the app's intro changes, copy it again and change `/vendor/gsap.min.js` to `vendor/gsap.min.js`.
