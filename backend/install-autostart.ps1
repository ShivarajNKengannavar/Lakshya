# One-time setup so JobPilot runs by itself when you log in to Windows.
#   .\backend\install-autostart.ps1          do it
#   .\backend\install-autostart.ps1 -DryRun  only show what would happen
# Undo with .\backend\uninstall-autostart.ps1
param([switch]$DryRun)
$ErrorActionPreference = 'Stop'
$backend = $PSScriptRoot
$repo = Split-Path $backend -Parent
$frontend = Join-Path $repo 'frontend'
$taskName = 'JobPilot Backend'
$passFile = Join-Path $backend '.env.dbpass.secure'
function Step($text) { Write-Host "`n> $text" -ForegroundColor Cyan }
function Run($what, [scriptblock]$block) { if ($DryRun) { Write-Host "  [dry run] $what" } else { & $block } }

Step 'Checking tools'
$java = (Get-Command java -ErrorAction Stop).Source
$npm = (Get-Command npm -ErrorAction Stop).Source
Write-Host "  java: $java"
Write-Host "  npm:  $npm"
if (-not (Test-Path (Join-Path $backend '.env.local.ps1'))) { Write-Warning 'backend\.env.local.ps1 not found: sign-in settings will be missing.' }

Step 'Saving the database password (encrypted; only your Windows account can read it)'
if ((Test-Path $passFile) -and -not $DryRun) {
  $answer = Read-Host '  A saved password already exists. Replace it? (y/N)'
  $savePassword = $answer -match '^[yY]'
} else { $savePassword = $true }
if ($savePassword) {
  Run "ask for the jobpilot_user password and write $passFile" {
    $secure = Read-Host '  PostgreSQL password for jobpilot_user' -AsSecureString
    $plain = [System.Net.NetworkCredential]::new('', $secure).Password
    $psql = Get-ChildItem 'C:\Program Files\PostgreSQL\*\bin\psql.exe' -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($psql) {
      $env:PGPASSWORD = $plain
      & $psql.FullName -U jobpilot_user -h 127.0.0.1 -d jobpilot_db -tAc 'select 1' 2>$null | Out-Null
      $ok = $LASTEXITCODE -eq 0
      Remove-Item Env:PGPASSWORD
      if (-not $ok) { throw 'PostgreSQL rejected that password. Nothing was saved; run the installer again.' }
      Write-Host '  Password checked against PostgreSQL: OK' -ForegroundColor Green
    }
    $secure | ConvertFrom-SecureString | Set-Content $passFile -Encoding ascii
  }
}

Step 'Building the website'
Run "npm ci and npm run build in $frontend" {
  Push-Location $frontend
  try { & $npm ci --no-audit --no-fund; if ($LASTEXITCODE) { throw 'npm ci failed' }
        & $npm run build; if ($LASTEXITCODE) { throw 'npm run build failed' } }
  finally { Pop-Location }
}

Step 'Building the backend'
Run "mvnw package in $backend" {
  Push-Location $backend
  try { & .\mvnw.cmd -q -DskipTests package; if ($LASTEXITCODE) { throw 'backend build failed' } }
  finally { Pop-Location }
}

Step "Registering the logon task '$taskName' (starts hidden, restarts if it stops)"
$arguments = "-NoProfile -WindowStyle Hidden -ExecutionPolicy Bypass -File `"$backend\start-backend.ps1`" -Background -Java `"$java`""
Run "register task: powershell.exe $arguments" {
  $action = New-ScheduledTaskAction -Execute 'powershell.exe' -Argument $arguments -WorkingDirectory $backend
  $trigger = New-ScheduledTaskTrigger -AtLogOn -User "$env:USERDOMAIN\$env:USERNAME"
  $settings = New-ScheduledTaskSettingsSet -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries -StartWhenAvailable `
    -ExecutionTimeLimit ([TimeSpan]::Zero) -RestartCount 5 -RestartInterval (New-TimeSpan -Minutes 1) -MultipleInstances IgnoreNew
  $principal = New-ScheduledTaskPrincipal -UserId "$env:USERDOMAIN\$env:USERNAME" -LogonType Interactive -RunLevel Limited
  Register-ScheduledTask -TaskName $taskName -Action $action -Trigger $trigger -Settings $settings -Principal $principal `
    -Description 'Starts the JobPilot backend and website (http://localhost:8080) at logon.' -Force | Out-Null
}

Step 'Chrome in the background at logon (for auto-apply)'
$startup = [Environment]::GetFolderPath('Startup')
$shortcut = Join-Path $startup 'JobPilot Chrome (background).lnk'
$chrome = @("$env:ProgramFiles\Google\Chrome\Application\chrome.exe", "${env:ProgramFiles(x86)}\Google\Chrome\Application\chrome.exe",
            "$env:LOCALAPPDATA\Google\Chrome\Application\chrome.exe") | Where-Object { Test-Path $_ } | Select-Object -First 1
if (-not $chrome) { Write-Host '  Chrome not found; skipped.' }
elseif ($DryRun) { Write-Host "  [dry run] would offer a startup shortcut: $chrome --no-startup-window" }
else {
  $answer = Read-Host '  Start Chrome invisibly at logon so auto-apply runs without open windows? (y/N)'
  if ($answer -match '^[yY]') {
    $shell = New-Object -ComObject WScript.Shell
    $link = $shell.CreateShortcut($shortcut)
    $link.TargetPath = $chrome; $link.Arguments = '--no-startup-window'; $link.Description = 'JobPilot auto-apply (Chrome without a window)'
    $link.Save()
    Write-Host '  Added. Chrome will run in the background after you log in.' -ForegroundColor Green
  } else { Write-Host '  Skipped. Auto-apply runs while Chrome is open.' }
}

Step 'Starting JobPilot now'
Run "start task '$taskName' and wait for http://localhost:8080" {
  Start-ScheduledTask -TaskName $taskName
  $up = $false
  for ($i = 0; $i -lt 60 -and -not $up; $i++) {
    Start-Sleep -Seconds 2
    try { $up = (Invoke-WebRequest -UseBasicParsing http://127.0.0.1:8080/actuator/health -TimeoutSec 3).StatusCode -eq 200 } catch { }
  }
  if ($up) { Write-Host '  JobPilot is running: open http://localhost:8080' -ForegroundColor Green }
  else { Write-Warning "Not up yet. Check $backend\logs\backend.log" }
}

Write-Host "`nDone. From now on JobPilot starts by itself when you log in." -ForegroundColor Green
Write-Host 'One manual step for Google sign-in: add http://localhost:8080 to Authorized JavaScript origins of your Google OAuth client.'
Write-Host 'After pulling code changes, run this installer again to rebuild.'
