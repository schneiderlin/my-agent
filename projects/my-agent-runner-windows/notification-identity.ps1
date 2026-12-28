# Owns the per-user AppUserModelId registration that lets the Windows Toast
# adapter deliver notifications. Windows rejects CreateToastNotifier for an
# unregistered id, so the Runner reports "unavailable" until this runs.
#
# The id must match `app_user_model_id` in native/desktop_shell.cpp; that constant
# is what the adapter asks the Toast subsystem for.
param(
  [Parameter(Mandatory = $true)][ValidateSet('register', 'remove')][string]$Action,
  [string]$InstallDirectory
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

$appUserModelId = 'com.zihao.my-agent-runner'
$keyPath = "HKCU:\Software\Classes\AppUserModelId\$appUserModelId"

if ($Action -eq 'remove') {
  # Only this identity. Notification settings, badges and the delivered history
  # belong to Windows and are left for it to collect.
  Remove-Item -LiteralPath $keyPath -Recurse -Force -ErrorAction SilentlyContinue
  Write-Host "Removed notification identity $appUserModelId"
  return
}

# New-Item/New-ItemProperty with -Force keep this idempotent across upgrades.
New-Item -Path $keyPath -Force | Out-Null
New-ItemProperty -Path $keyPath -Name 'DisplayName' -Value 'My Agent Runner' `
  -PropertyType String -Force | Out-Null
New-ItemProperty -Path $keyPath -Name 'ShowInSettings' -Value 1 `
  -PropertyType DWord -Force | Out-Null
if ($InstallDirectory) {
  $icon = Join-Path ([IO.Path]::GetFullPath($InstallDirectory).TrimEnd('\')) 'AppIcon.ico'
  if (Test-Path -LiteralPath $icon) {
    New-ItemProperty -Path $keyPath -Name 'IconUri' -Value $icon `
      -PropertyType String -Force | Out-Null
  } else {
    Write-Warning "Notification icon is missing from $InstallDirectory; Settings shows a default icon."
  }
}
Write-Host "Registered notification identity $appUserModelId"
