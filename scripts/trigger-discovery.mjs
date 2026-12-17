// Optional paid Render Cron Job command. Requires Node.js 20+; no npm dependencies.
const origin = process.env.JOBPILOT_BACKEND_URL || '';
const key = process.env.JOBPILOT_CRON_SECRET || '';
if (!/^https:\/\/[^/]+\.[^/]+\/?$/.test(origin) || key.length < 32) {
  console.error('Set HTTPS JOBPILOT_BACKEND_URL and 32+ character JOBPILOT_CRON_SECRET');
  process.exit(1);
}
try {
  const response = await fetch(origin.replace(/\/$/, '') + '/api/cron/discover', {
    method: 'POST',
    headers: { 'X-JobPilot-Cron-Key': key },
    signal: AbortSignal.timeout(240_000),
  });
  const body = await response.text();
  if (!response.ok) throw new Error('Discovery request failed: HTTP ' + response.status);
  console.log('Discovery successfully invoked:', body.slice(0, 1200));
} catch (error) {
  console.error(error instanceof Error ? error.message : String(error));
  process.exitCode = 1;
}
