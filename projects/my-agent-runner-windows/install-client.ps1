param(
  [Parameter(Mandatory=$true)][string]$PackageDirectory,
  [Parameter(Mandatory=$true)][string]$InstallDirectory,
  [switch]$TestFailBeforePromotion,
  # The isolated packaging test installs to a temporary directory, so it must not
  # repoint the real per-user notification identity at files that then vanish.
  [switch]$SkipNotificationIdentity,
  [scriptblock]$AfterPromotion
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
# This script is embedded in Setup.exe. It is not needed on the customer machine.
function Assert-Stopped([string]$Executable) {
  if (Test-Path -LiteralPath "$install.desktop-update\pending.json") { throw 'Recover the pending Desktop update first.' }
  $target = [IO.Path]::GetFullPath($Executable)
  $running = @(Get-CimInstance Win32_Process -Filter "Name = 'my-agent-runner.exe'" -ErrorAction Stop |
    Where-Object { $_.ExecutablePath -and
      [IO.Path]::GetFullPath($_.ExecutablePath).Equals($target, [StringComparison]::OrdinalIgnoreCase) })
  if ($running.Count) {
    throw 'My Agent Runner is running. Quit it from the tray, then run this installer again. No program or user data was replaced.'
  }
}
function Assert-NoReparsePoint([string]$Path) {
  if (Test-Path -LiteralPath $Path) {
    $items = @(Get-Item -LiteralPath $Path -Force) + @(Get-ChildItem -LiteralPath $Path -Recurse -Force)
    if ($items | Where-Object { $_.Attributes -band [IO.FileAttributes]::ReparsePoint }) {
      throw "Refusing a program directory containing reparse points: $Path"
    }
  }
}
$package = (Resolve-Path -LiteralPath $PackageDirectory).Path
$install = [IO.Path]::GetFullPath($InstallDirectory).TrimEnd('\')
$executable = Join-Path $install 'my-agent-runner.exe'
foreach ($name in @('my-agent-runner.exe', 'webview.dll', 'desktop_shell.dll',
                    'libcrypto-3-x64.dll', 'libssl-3-x64.dll', 'bin\rg.exe',
                    'resources\runner-ui.js', 'resources\runner-ui.css')) {
  $item = Get-Item -LiteralPath (Join-Path $package $name) -ErrorAction Stop
  if (!($item -is [IO.FileInfo]) -or !$item.Length) { throw "Incomplete Runner package: $name" }
}
Assert-Stopped $executable
Assert-NoReparsePoint $package
Assert-NoReparsePoint $install
$parent = Split-Path $install -Parent
New-Item -ItemType Directory -Force $parent | Out-Null
$id = [guid]::NewGuid().ToString('N')
$stage = Join-Path $parent "app.stage-$id"
$backup = Join-Path $parent 'My Agent Runner.previous'
$replaced = $false
$promoted = $false
try {
  # The old directory is not touched until a complete, reparse-free copy exists.
  New-Item -ItemType Directory $stage | Out-Null
  Get-ChildItem -LiteralPath $package -Force | Copy-Item -Destination $stage -Recurse -Force
  Assert-Stopped $executable
  Assert-NoReparsePoint $backup
  if (Test-Path -LiteralPath $backup) { Remove-Item -LiteralPath $backup -Recurse -Force }
  if (Test-Path -LiteralPath $install) {
    if (Test-Path -LiteralPath $executable) {
      Move-Item -LiteralPath $install -Destination $backup
      $replaced = $true
    } elseif (Get-ChildItem -LiteralPath $install -Force) {
      throw "Refusing to replace a non-Runner program directory: $install"
    } else {
      # Inno Setup creates {app} before [Run] even though the application
      # payload is promoted atomically by this script.
      Remove-Item -LiteralPath $install -Force
    }
  }
  if ($TestFailBeforePromotion) { throw 'Simulated pre-promotion failure' }
  Move-Item -LiteralPath $stage -Destination $install
  $promoted = $true
  # For in-app updates, a failed relaunch must undo the replacement too.
  if ($AfterPromotion) { & $AfterPromotion }
} catch {
  if ($promoted) { Remove-Item -LiteralPath $install -Recurse -Force }
  if ($replaced) { Move-Item -LiteralPath $backup -Destination $install }
  throw
} finally {
  if (Test-Path -LiteralPath $stage) { Remove-Item -LiteralPath $stage -Recurse -Force }
}
# Keep only program files for manual disaster recovery. A later upgrade replaces
# this backup; it never points at or contains the user's data directory.
# Notifications need this per-user identity; a failure here must not undo a
# promotion that already succeeded, so it only warns.
if (-not $SkipNotificationIdentity) {
  try {
    & (Join-Path $PSScriptRoot 'notification-identity.ps1') -Action register -InstallDirectory $install
  } catch {
    Write-Warning "System notifications will be unavailable: $($_.Exception.Message)"
  }
}
Write-Host "Installed Runner at $install"
if ($replaced) { Write-Host "Previous program files retained at $backup" }
