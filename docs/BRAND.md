# Lakshya logo kit

## What's in here

| File | Use it for |
|---|---|
| `lakshya-icon.svg` | The main logo mark (rounded tile). Sidebar, login screen, emails. |
| `lakshya-icon-animated.svg` | Same mark, alive: road rolls, eye blinks, target pulses. Website header. |
| `lakshya-icon-square.svg` | Square-cornered version. Phones and app stores round the corners themselves. |
| `lakshya-logo-on-dark.svg` | Icon + "lakshya" wordmark, for navy or dark backgrounds. |
| `lakshya-logo-on-light.svg` | Icon + "lakshya" wordmark, for white or off-white backgrounds. |
| `favicon.svg`, `favicon.ico`, `favicon-32.png`, `favicon-16.png` | Browser tab icon. A bolder, simplified mark so it stays clear at 16px. |
| `apple-touch-icon.png` (180px) | iPhone "Add to Home Screen". |
| `icon-192.png`, `icon-512.png`, `app-icon-1024.png` | Android, installable web app, app stores. |
| `site.webmanifest` | Tells phones your app name, colours and icons. |
| `LakshyaLogo.jsx` | React component, static or animated, with or without the wordmark. |

The wordmark in the lockup SVGs is converted to vector outlines, so it looks right even without the font installed.

## Step 1: copy the files

- **React (Vite):** put every file except `LakshyaLogo.jsx` and this README into `public/`. Put `LakshyaLogo.jsx` into `src/components/`.
- **Create React App:** same, `public/` for files and `src/components/` for the component.
- **Plain HTML served by Spring Boot:** put the files into `src/main/resources/static/`.

## Step 2: add these lines inside `<head>`

In `index.html` (React) or your main HTML page:

```html
<link rel="icon" href="/favicon.svg" type="image/svg+xml">
<link rel="icon" href="/favicon.ico" sizes="any">
<link rel="apple-touch-icon" href="/apple-touch-icon.png">
<link rel="manifest" href="/site.webmanifest">
<meta name="theme-color" content="#002FA7">
<title>Lakshya: only the jobs that fit you</title>
```

## Step 3: use the logo in your UI

**React:**

```jsx
import LakshyaLogo from "./components/LakshyaLogo";

// Sidebar header (replaces the old jobpilot logo)
<LakshyaLogo size={36} withWordmark />

// Website header, alive
<LakshyaLogo size={44} animated withWordmark />

// Loading state while Ollama tailors a resume
<LakshyaLogo size={64} animated />
```

**Plain HTML:**

```html
<img src="/lakshya-logo-on-dark.svg" alt="Lakshya" height="40">
<img src="/lakshya-icon-animated.svg" alt="Lakshya" width="44">
```

## Step 4: don't forget these

- **Google sign-in:** in Google Cloud Console, open your OAuth consent screen, then change the app name (it still says "Sarathi") to **Lakshya** and upload `icon-512.png` as the app logo.
- **Rename everywhere:** "JobPilot", "AI Pilot" and "Autopilot" in your UI text, page titles and emails.
- **Wordmark font:** `LakshyaLogo.jsx` uses Unbounded for the word. Add this to `<head>` if you use `withWordmark`:
  `<link href="https://fonts.googleapis.com/css2?family=Unbounded:wght@900&display=swap" rel="stylesheet">`

## Brand rules

- Klein blue `#002FA7`, navy `#060A1F`, road `#00135C`, lime `#D4FF3A`, white.
- Never stretch, recolour, outline or add shadows to the mark.
- Leave empty space around the logo of at least the width of the eye.
- Under 32px, always use the favicon version, not the detailed icon.
