# Undoes install-autostart.ps1: removes the logon task and the Chrome startup shortcut.
#   .\backend\uninstall-autostart.ps1                    keep the saved (encrypted) database password
#   .\backend\uninstall-autostart.ps1 -RemovePassword   also delete it
param([switch]$RemovePassword)
$ErrorActionPreference = 'Stop'
$taskName = 'Lakshya Backend'
$task = Get-ScheduledTask -TaskName $taskName -ErrorAction SilentlyContinue
if ($task) {
  Stop-ScheduledTask -TaskName $taskName -ErrorAction SilentlyContinue
  Unregister-ScheduledTask -TaskName $taskName -Confirm:$false
  Write-Host "Removed the logon task '$taskName'."
} else { Write-Host 'No logon task found.' }
# Stop a backend still running from the task (only java processes running the Lakshya jar).
Get-CimInstance Win32_Process -Filter "Name='java.exe'" | Where-Object { $_.CommandLine -match 'backend-[0-9.]+(-SNAPSHOT)?\.jar' } |
  ForEach-Object { Stop-Process -Id $_.ProcessId -Confirm:$false; Write-Host "Stopped Lakshya backend (process $($_.ProcessId))." }
$shortcut = Join-Path ([Environment]::GetFolderPath('Startup')) 'Lakshya Chrome (background).lnk'
if (Test-Path $shortcut) { Remove-Item $shortcut -Confirm:$false; Write-Host 'Removed the Chrome startup shortcut.' }
if ($RemovePassword) {
  $pass = Join-Path $PSScriptRoot '.env.dbpass.secure'
  if (Test-Path $pass) { Remove-Item $pass -Confirm:$false; Write-Host 'Deleted the saved database password.' }
}
Write-Host 'Lakshya will no longer start by itself. Start it manually with backend\start-backend.ps1.'
