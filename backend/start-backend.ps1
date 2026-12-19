# Starts the JobPilot backend for local development.
# Loads settings from .env.local.ps1 next to this script (git-ignored), asks for the
# database password if it is not already set, then runs Spring Boot on port 8080.
# Usage (from anywhere):  .\backend\start-backend.ps1
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

$local = Join-Path $PSScriptRoot '.env.local.ps1'
if (Test-Path $local) {
  . $local
} else {
  Write-Warning 'No backend\.env.local.ps1 found: Google sign-in and the extension key are not configured.'
}

if (-not $env:JOBPILOT_DB_PASSWORD -and -not $env:DB_PASSWORD) {
  $secure = Read-Host 'PostgreSQL password for jobpilot_user' -AsSecureString
  $env:JOBPILOT_DB_PASSWORD = [System.Net.NetworkCredential]::new('', $secure).Password
}

if ($env:JOBPILOT_GOOGLE_CLIENT_ID) {
  if (-not $env:JOBPILOT_GOOGLE_OWNER_EMAIL) { throw 'JOBPILOT_GOOGLE_CLIENT_ID is set but JOBPILOT_GOOGLE_OWNER_EMAIL is not; every request would be refused.' }
  Write-Host "Website sign-in: Google, owner $($env:JOBPILOT_GOOGLE_OWNER_EMAIL). Open http://localhost:5173" -ForegroundColor Green
} elseif ($env:JOBPILOT_ACCESS_TOKEN) {
  Write-Host 'Website sign-in: access key (JOBPILOT_ACCESS_TOKEN).' -ForegroundColor Green
} else {
  Write-Warning 'No website sign-in configured: the API will refuse requests (HTTP 503).'
}
if ($env:JOBPILOT_EXTENSION_KEY) { Write-Host 'Browser extension key: configured.' }

& .\mvnw.cmd spring-boot:run
