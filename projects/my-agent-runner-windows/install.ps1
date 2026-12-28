param([string]$PackageDirectory = "$PSScriptRoot\dist\My Agent Runner")
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

# Fixed per-user destinations: never install into or remove the app's data folder.
$programs = Join-Path $env:LOCALAPPDATA 'Programs'
$install = Join-Path $programs 'My Agent Runner'
$shortcutDirectory = [Environment]::GetFolderPath('Programs')
$shortcut = Join-Path $shortcutDirectory 'My Agent Runner.lnk'
$package = (Resolve-Path -LiteralPath $PackageDirectory).Path
foreach ($name in @('my-agent-runner.exe', 'webview.dll', 'desktop_shell.dll',
                    'libcrypto-3-x64.dll', 'libssl-3-x64.dll')) {
  $path = Join-Path $package $name
  if (!(Test-Path -LiteralPath $path)) {
    throw "Incomplete package: missing $name. Run bb my-agent-runner:build-windows first."
  }
  $item = Get-Item -LiteralPath $path -Force
  if (!($item -is [IO.FileInfo])) { throw "Incomplete package: $name must be a file." }
  if (!$item.Length) { throw "Incomplete package: $name is empty." }
}
foreach ($name in @('resources', 'licenses')) {
  $path = Join-Path $package $name
  if (!(Test-Path -LiteralPath $path)) {
    throw "Incomplete package: missing $name. Run bb my-agent-runner:build-windows first."
  }
  if (!((Get-Item -LiteralPath $path -Force) -is [IO.DirectoryInfo])) {
    throw "Incomplete package: $name must be a directory."
  }
}
function Assert-Stopped {
  if (Get-Process -Name 'my-agent-runner' -ErrorAction SilentlyContinue) {
    throw 'My Agent Runner is running. Use its normal Quit command, then retry; no process was stopped.'
  }
}
function Assert-NoReparsePoint([string]$Path) {
  if (Test-Path -LiteralPath $Path) {
    $items = @(Get-Item -LiteralPath $Path -Force) + @(Get-ChildItem -LiteralPath $Path -Recurse -Force)
    if ($items | Where-Object { $_.Attributes -band [IO.FileAttributes]::ReparsePoint }) {
      throw "Refusing to replace/copy a directory containing reparse points: $Path"
    }
  }
}
Assert-Stopped
Assert-NoReparsePoint $package
Assert-NoReparsePoint $install
New-Item -ItemType Directory -Force $programs, $shortcutDirectory | Out-Null
$id = [guid]::NewGuid().ToString('N')
$stage = Join-Path $programs "My Agent Runner.stage-$id"
$backup = Join-Path $programs "My Agent Runner.backup-$id"
$temporaryShortcut = Join-Path $shortcutDirectory "My Agent Runner.$id.lnk"
$replaced = $false
$promoted = $false
try {
  New-Item -ItemType Directory $stage | Out-Null
  Get-ChildItem -LiteralPath $package -Force | Copy-Item -Destination $stage -Recurse -Force
  $shell = New-Object -ComObject WScript.Shell
  $link = $shell.CreateShortcut($temporaryShortcut)
  $link.TargetPath = Join-Path $install 'my-agent-runner.exe'
  $link.WorkingDirectory = $install
  $link.IconLocation = "$install\my-agent-runner.exe,0"
  $link.Description = 'My Agent Runner'
  $link.Save()
  Assert-Stopped
  if (Test-Path -LiteralPath $install) {
    Move-Item -LiteralPath $install -Destination $backup
    $replaced = $true
  }
  Move-Item -LiteralPath $stage -Destination $install
  $promoted = $true
  Move-Item -LiteralPath $temporaryShortcut -Destination $shortcut -Force
} catch {
  if ($promoted) { Remove-Item -LiteralPath $install -Recurse -Force }
  if ($replaced) { Move-Item -LiteralPath $backup -Destination $install }
  throw
} finally {
  if (Test-Path -LiteralPath $stage) { Remove-Item -LiteralPath $stage -Recurse -Force }
  if (Test-Path -LiteralPath $temporaryShortcut) { Remove-Item -LiteralPath $temporaryShortcut -Force }
}
if ($replaced) { Remove-Item -LiteralPath $backup -Recurse -Force }
# Notifications stay unavailable until this per-user identity exists. The Runner
# is already installed, so only warn if the registration fails.
try {
  & (Join-Path $PSScriptRoot 'notification-identity.ps1') -Action register -InstallDirectory $install
} catch {
  Write-Warning "System notifications will be unavailable: $($_.Exception.Message)"
}
Write-Host "Installed: $install"
Write-Host "Start menu: $shortcut"
Write-Host 'Press the Windows key and search for My Agent Runner. User data was not modified.'
