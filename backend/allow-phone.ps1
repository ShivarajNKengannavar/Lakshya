# Lets the Lakshya phone app reach Lakshya on this computer over your Wi-Fi or your phone's hotspot.
#   .\backend\allow-phone.ps1           turn phone access on (run PowerShell as administrator)
#   .\backend\allow-phone.ps1 -Remove   turn it off again
# What it does:
#   1. Allows Lakshya's port through Windows Firewall on PRIVATE networks only (never on public Wi-Fi).
#   2. Offers to mark the network you are on now as private (for example your own phone's hotspot).
#   3. Makes Lakshya listen on the network (LAKSHYA_BIND_ADDRESS=0.0.0.0 in backend\.env.local.ps1).
#   4. Prints the address to type into the phone app.
param([switch]$Remove, [int]$Port = 8080)
$ErrorActionPreference = 'Stop'
$rule = 'Lakshya (phone access)'
$local = Join-Path $PSScriptRoot '.env.local.ps1'
$line = '$env:LAKSHYA_BIND_ADDRESS = "0.0.0.0"   # added by allow-phone.ps1: phone access on private networks'

$admin = ([Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
if (-not $admin) { throw 'Please run PowerShell as administrator (right-click PowerShell, Run as administrator), then run this script again.' }

if ($Remove) {
  Get-NetFirewallRule -DisplayName $rule -ErrorAction SilentlyContinue | Remove-NetFirewallRule
  if (Test-Path $local) { (Get-Content $local) | Where-Object { $_ -notlike '*added by allow-phone.ps1*' } | Set-Content $local -Encoding utf8 }
  Write-Host 'Phone access is off. Restart Lakshya for it to take effect.' -ForegroundColor Green
  return
}

# 1. Firewall: private networks only
Get-NetFirewallRule -DisplayName $rule -ErrorAction SilentlyContinue | Remove-NetFirewallRule
New-NetFirewallRule -DisplayName $rule -Direction Inbound -Protocol TCP -LocalPort $Port -Action Allow -Profile Private `
  -Description 'Lets the Lakshya phone app reach Lakshya on this computer. Private networks only.' | Out-Null
Write-Host "Firewall: port $Port allowed on private networks only." -ForegroundColor Green

# 2. The current network must be private for the rule to apply
$public = Get-NetConnectionProfile | Where-Object { $_.NetworkCategory -eq 'Public' -and $_.IPv4Connectivity -ne 'Disconnected' }
foreach ($p in $public) {
  $answer = Read-Host "The network '$($p.Name)' ($($p.InterfaceAlias)) is set to Public, so the phone can't connect. Is it your own network or your phone's hotspot? Mark it Private? (y/N)"
  if ($answer -match '^[yY]') { Set-NetConnectionProfile -InterfaceIndex $p.InterfaceIndex -NetworkCategory Private; Write-Host "  '$($p.Name)' is now Private." -ForegroundColor Green }
  else { Write-Host "  Left as Public. The phone can only connect on a private network." }
}

# 3. Listen on the network (when started with start-backend.ps1 or the logon task)
if (-not (Test-Path $local)) { New-Item $local -ItemType File | Out-Null }
if (-not (Select-String -Path $local -SimpleMatch 'added by allow-phone.ps1' -Quiet)) { Add-Content $local $line -Encoding utf8 }
Write-Host 'Lakshya will listen on the network from its next start. Restart it now (or log off and on if it starts at logon).' -ForegroundColor Green
Write-Host 'Using Docker instead? In docker-compose.yml change "127.0.0.1:8080:8080" to "8080:8080", then: docker compose up -d'

# 4. The address for the phone
$ips = Get-NetIPAddress -AddressFamily IPv4 | Where-Object {
  $_.IPAddress -notlike '127.*' -and $_.IPAddress -notlike '169.254.*' -and $_.InterfaceAlias -notmatch 'vEthernet|WSL|Loopback|VirtualBox|VMware'
}
Write-Host "`nIn the phone app, type one of these addresses:" -ForegroundColor Cyan
foreach ($ip in $ips) { Write-Host ("  http://{0}:{1}   ({2})" -f $ip.IPAddress, $Port, $ip.InterfaceAlias) }
Write-Host "`nThen in Lakshya on this computer: Settings, Connected devices, create a key of type 'Phone app', and paste it into the app."
