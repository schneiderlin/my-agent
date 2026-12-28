param(
  [Parameter(Mandatory=$true)][string]$InstallDirectory,
  # The isolated packaging test uninstalls from a temporary directory, so it must
  # not delete the real per-user notification identity.
  [switch]$SkipNotificationIdentity
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$install = [IO.Path]::GetFullPath($InstallDirectory).TrimEnd('\')
$parent = Split-Path $install -Parent
$backup = Join-Path $parent 'My Agent Runner.previous'
$target = Join-Path $install 'my-agent-runner.exe'
$state = "$install.desktop-update"
if (Test-Path -LiteralPath "$state\pending.json") { throw 'Recover the pending Desktop update first.' }
$running = @(Get-CimInstance Win32_Process -Filter "Name = 'my-agent-runner.exe'" -ErrorAction Stop |
  Where-Object { $_.ExecutablePath -and
    [IO.Path]::GetFullPath($_.ExecutablePath).Equals($target, [StringComparison]::OrdinalIgnoreCase) })
if ($running.Count) {
  throw 'My Agent Runner is running. Quit it from the tray, then uninstall again.'
}
# Only remove application files. Never enumerate or remove the user's data,
# credential, log or WebView2 profile directories.
if (Test-Path -LiteralPath $install) {
  $items = @(Get-Item -LiteralPath $install -Force) + @(Get-ChildItem -LiteralPath $install -Recurse -Force)
  if ($items | Where-Object { $_.Attributes -band [IO.FileAttributes]::ReparsePoint }) {
    throw 'Refusing to remove a program directory containing reparse points.'
  }
  Remove-Item -LiteralPath $install -Recurse -Force
}
if (Test-Path -LiteralPath $backup) {
  $items = @(Get-Item -LiteralPath $backup -Force) + @(Get-ChildItem -LiteralPath $backup -Recurse -Force)
  if ($items | Where-Object { $_.Attributes -band [IO.FileAttributes]::ReparsePoint }) {
    throw 'Refusing to remove a previous-program directory containing reparse points.'
  }
  Remove-Item -LiteralPath $backup -Recurse -Force
}
if (Test-Path -LiteralPath "$state\helper.lock" -PathType Leaf) {
  $items = @(Get-Item -LiteralPath $state -Force) + @(Get-ChildItem -LiteralPath $state -Recurse -Force)
  if ($items | Where-Object { $_.Attributes -band [IO.FileAttributes]::ReparsePoint }) {
    throw 'Refusing to remove a Desktop backup containing reparse points.'
  }
  Remove-Item -LiteralPath $state -Recurse -Force
}
# The notification identity is ours, so it goes with the program files. Installs
# from before notifications existed never registered one and ship no helper.
$identity = Join-Path $PSScriptRoot 'notification-identity.ps1'
if (-not $SkipNotificationIdentity -and (Test-Path -LiteralPath $identity)) {
  & $identity -Action remove
}
