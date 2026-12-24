# Starts the Lakshya backend, which also serves the website at http://localhost:8080.
#   .\backend\start-backend.ps1              Interactive: asks for the database password if none is stored.
#   .\backend\start-backend.ps1 -Background  Used by the logon task (install-autostart.ps1): no prompts,
#                                            runs the built jar, writes output to backend\logs\backend.log.
# Settings come from .env.local.ps1 next to this script (git-ignored).
param([switch]$Background, [string]$Java = 'java')
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

$local = Join-Path $PSScriptRoot '.env.local.ps1'
if (Test-Path $local) { . $local }
# Old setting names (JOBPILOT_*) still work: copy them to the new LAKSHYA_* names when those are not set.
Get-ChildItem Env: | Where-Object { $_.Name -like 'JOBPILOT_*' } | ForEach-Object {
  $new = 'LAKSHYA_' + $_.Name.Substring(9)
  if (-not [Environment]::GetEnvironmentVariable($new)) { Set-Item "Env:$new" $_.Value }
}
elseif (-not $Background) { Write-Warning 'No backend\.env.local.ps1 found: Google sign-in and the extension key are not configured.' }

# Database password: environment, then the encrypted copy saved by install-autostart.ps1, then ask.
$stored = Join-Path $PSScriptRoot '.env.dbpass.secure'
if (-not $env:LAKSHYA_DB_PASSWORD -and -not $env:DB_PASSWORD -and (Test-Path $stored)) {
  $secure = Get-Content $stored -Raw | ConvertTo-SecureString   # Windows DPAPI: only this Windows user can decrypt it
  $env:LAKSHYA_DB_PASSWORD = [System.Net.NetworkCredential]::new('', $secure).Password
}
if (-not $env:LAKSHYA_DB_PASSWORD -and -not $env:DB_PASSWORD) {
  if ($Background) { throw 'No stored database password. Run backend\install-autostart.ps1 again.' }
  $secure = Read-Host 'PostgreSQL password for jobpilot_user' -AsSecureString
  $env:LAKSHYA_DB_PASSWORD = [System.Net.NetworkCredential]::new('', $secure).Password
}

# Serve the built website from the backend, so `npm run dev` is not needed.
$dist = Join-Path (Split-Path $PSScriptRoot -Parent) 'frontend\dist'
if (Test-Path (Join-Path $dist 'index.html')) { $env:LAKSHYA_FRONTEND_DIST = ($dist.Replace([char]92, [char]47)) + '/' }

if (-not $Background) {
  if ($env:LAKSHYA_GOOGLE_CLIENT_ID) {
    if (-not $env:LAKSHYA_GOOGLE_OWNER_EMAIL) { throw 'LAKSHYA_GOOGLE_CLIENT_ID is set but LAKSHYA_GOOGLE_OWNER_EMAIL is not; every request would be refused.' }
    Write-Host "Website sign-in: Google, owner $($env:LAKSHYA_GOOGLE_OWNER_EMAIL)." -ForegroundColor Green
  } elseif ($env:LAKSHYA_ACCESS_TOKEN) {
    Write-Host 'Website sign-in: access key (LAKSHYA_ACCESS_TOKEN).' -ForegroundColor Green
  } else {
    Write-Warning 'No website sign-in configured: the API will refuse requests (HTTP 503).'
  }
  if ($env:LAKSHYA_FRONTEND_DIST) { Write-Host 'Website: http://localhost:8080 (built version). For live editing use npm run dev on port 5173.' -ForegroundColor Green }
  else { Write-Host 'Website not built yet: run npm run build in frontend, or use npm run dev on port 5173.' }
  & .\mvnw.cmd spring-boot:run
  return
}

# Background mode: run the packaged jar and append all output to a log file.
$jar = Get-ChildItem (Join-Path $PSScriptRoot 'target') -Filter 'backend-*.jar' -ErrorAction SilentlyContinue |
  Where-Object { $_.Name -notlike '*.original' } | Sort-Object LastWriteTime -Descending | Select-Object -First 1
if (-not $jar) { throw 'Backend jar not found. Run backend\install-autostart.ps1 again.' }
$logs = Join-Path $PSScriptRoot 'logs'
New-Item -ItemType Directory -Force $logs | Out-Null
$log = Join-Path $logs 'backend.log'
if ((Test-Path $log) -and (Get-Item $log).Length -gt 20MB) { Move-Item $log (Join-Path $logs 'backend.old.log') -Force }
"==== Lakshya backend starting $(Get-Date -Format s) ====" | Out-File $log -Append -Encoding utf8
# Redirect at the cmd.exe level: in Windows PowerShell, Java's harmless stderr lines would otherwise become
# terminating errors under $ErrorActionPreference = 'Stop' and kill the backend.
$ErrorActionPreference = 'Continue'
& cmd.exe /d /c "`"$Java`" -jar `"$($jar.FullName)`" >> `"$log`" 2>&1"
exit $LASTEXITCODE   # non-zero lets the scheduled task restart it
