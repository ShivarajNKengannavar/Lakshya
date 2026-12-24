# Lakshya logo kit (v2: periwinkle road and transparent versions)

## Which file goes where

**Inside your app and website (no background, sits on your design):**

| File | Use it on |
|---|---|
| `lakshya-logo-on-dark.svg` / `.png` | Mark + "lakshya". Navy or blue backgrounds: sidebar, header, login. |
| `lakshya-logo-on-light.svg` / `.png` | Mark + "lakshya". White or off-white backgrounds: emails, documents, print. |
| `lakshya-mark-on-dark.svg` / `.png` | Just the mark, on dark backgrounds. Collapsed sidebar, loaders, small buttons. |
| `lakshya-mark-on-light.svg` / `.png` | Just the mark, on light backgrounds. |
| `lakshya-mark-on-dark-animated.svg`, `lakshya-mark-on-light-animated.svg` | Alive versions: road rolls, eye blinks, target pulses. |

**Where the system needs a square tile:**

| File | Use it for |
|---|---|
| `lakshya-icon.svg`, `icon-192.png`, `icon-512.png` | Android, installable web app, social media profile pictures. |
| `lakshya-icon-square.svg`, `app-icon-1024.png` | App stores (they round the corners themselves). |
| `apple-touch-icon.png` (180px) | iPhone "Add to Home Screen". |
| `lakshya-icon-animated.svg` | Tile version, alive. Splash or loading screens. |
| `favicon.svg`, `favicon.ico`, `favicon-32.png`, `favicon-16.png` | Browser tab. Bolder, simplified so it reads at 16px. |

Plus `site.webmanifest` (app name, colours, icons for phones) and `LakshyaLogo.jsx` (React component).

The word "lakshya" in the logo files is converted to vector outlines, so it looks right even without the font installed.

## Step 1: copy the files

- **React (Vite or Create React App):** every file except `LakshyaLogo.jsx` and this README into `public/`. `LakshyaLogo.jsx` into `src/components/`.
- **Plain HTML served by Spring Boot:** everything into `src/main/resources/static/`.

If you used the first kit, replace all the old files. The road colour changed in every file.

## Step 2: add these lines inside `<head>`

```html
<link rel="icon" href="/favicon.svg" type="image/svg+xml">
<link rel="icon" href="/favicon.ico" sizes="any">
<link rel="apple-touch-icon" href="/apple-touch-icon.png">
<link rel="manifest" href="/site.webmanifest">
<meta name="theme-color" content="#002FA7">
<title>Lakshya: only the jobs that fit you</title>
```

## Step 3: use the logo

**React:**

```jsx
import LakshyaLogo from "./components/LakshyaLogo";

// Sidebar on your navy UI: no tile, mark + word
<LakshyaLogo size={36} tile={false} withWordmark />

// Website header, alive
<LakshyaLogo size={40} tile={false} withWordmark animated />

// A white page or email preview
<LakshyaLogo size={36} tile={false} theme="light" withWordmark />

// Loading state while Ollama tailors a resume
<LakshyaLogo size={64} tile={false} animated />
```

**Plain HTML:**

```html
<img src="/lakshya-logo-on-dark.svg" alt="Lakshya" height="40">      <!-- dark UI -->
<img src="/lakshya-logo-on-light.svg" alt="Lakshya" height="40">     <!-- white pages -->
<img src="/lakshya-mark-on-dark-animated.svg" alt="Lakshya" height="48">
```

If you use `withWordmark` in React, load the font once in `<head>`:
`<link href="https://fonts.googleapis.com/css2?family=Unbounded:wght@900&display=swap" rel="stylesheet">`
(The SVG and PNG logo files don't need it.)

## Light and dark mode

**React:** use `theme="auto"` and the logo switches with your app:

```jsx
<LakshyaLogo size={36} tile={false} theme="auto" withWordmark />
```

It works out the mode from the page: `<html class="dark">` / `<html class="light">`, or `data-theme="dark"` / `data-theme="light"` on `<html>` or `<body>`. If your app sets none of those, it follows the user's system setting.

If your app keeps the mode in React state instead, pass it in directly:

```jsx
<LakshyaLogo size={36} tile={false} theme={isDark ? "dark" : "light"} withWordmark />
```

**Plain HTML:** put both logos in the page and let CSS show the right one:

```html
<img class="logo-dark"  src="/lakshya-logo-on-dark.svg"  alt="Lakshya" height="40">
<img class="logo-light" src="/lakshya-logo-on-light.svg" alt="" height="40">

<style>
  .logo-light { display: none; }
  html.light .logo-dark  { display: none; }   /* change "html.light" to however your app marks light mode */
  html.light .logo-light { display: inline; }
</style>
```

**Favicon and app icons:** nothing to do. They keep the blue tile, which looks right in both modes.

## Step 4: don't forget

- **Google sign-in:** in Google Cloud Console's OAuth consent screen, change the app name from "Sarathi" to **Lakshya** and upload `icon-512.png`.
- **Rename everywhere:** "JobPilot", "AI Pilot", "Autopilot".

## Brand rules

- Colours: Klein blue `#002FA7`, navy `#060A1F`, periwinkle road `#A9B8FF`, lime `#D4FF3A`, white.
- On white backgrounds the road turns Klein blue and the target turns deeper lime `#9BC400`, so both stay visible.
- Dark-background versions on navy or blue; light-background versions on white or off-white. Never mix them up.
- Never stretch, recolour, outline or add shadows to the logo.
- Leave empty space around it of at least the width of the eye.
- Under 32px, use the favicon.
