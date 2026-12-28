# Isolated native packaging verification; never installs to or uninstalls the
# real per-user Runner, changes its shortcut, or touches its data directory.
param(
  [string]$Setup,
  [switch]$Slim
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$project = $PSScriptRoot
$work = Join-Path ([IO.Path]::GetTempPath()) ("runner-offline-test-" + [guid]::NewGuid())
if (!$Setup) {
  & "$project\build-offline-installer.ps1" -SkipDependencies -IsolatedTest -Slim:$Slim -UninstallDataDir "$work\installed\.my-agent-runner-setup"
  if ($LASTEXITCODE -ne 0) { throw 'Isolated installer build failed.' }
  $suffix = if ($Slim) { '-slim-isolated-test' } else { '-isolated-test' }
  $Setup = (Get-ChildItem "$project\dist\MyAgentRunner-Setup-*-windows-x64$suffix.exe" |
    Sort-Object LastWriteTime -Descending | Select-Object -First 1).FullName
}
$Setup = (Resolve-Path $Setup).Path
if ($Setup -notmatch '-isolated-test\.exe$' -or ($Slim -and $Setup -notmatch '-slim-isolated-test\.exe$')) {
  throw 'Installer verification requires an isolated-test setup executable.'
}
$install = Join-Path $work 'installed\My Agent Runner'
$backup = Join-Path $work 'installed\My Agent Runner.previous'
$data = Join-Path $work 'customer-data\My Agent Runner'
$oldEnv = @{}
foreach ($name in @('LOCALAPPDATA', 'APPDATA', 'TEMP', 'TMP', 'PATH', 'MY_AGENT_RUNNER_TEST_APP_DATA')) {
  $oldEnv[$name] = [Environment]::GetEnvironmentVariable($name, 'Process')
}
function Run-Setup([string[]]$AdditionalArguments = @()) {
  $arguments = @('/VERYSILENT', '/SUPPRESSMSGBOXES', '/NORESTART',
    '/RUNNER_ISOLATED_TEST=1', "/DIR=`"$install`"", "/LOG=`"$work\setup.log`"") + $AdditionalArguments
  $process = Start-Process $Setup -ArgumentList $arguments -Wait -PassThru
  if ($process.ExitCode -ne 0) {
    if (Test-Path "$work\setup.log") { Get-Content "$work\setup.log" }
    throw "Setup failed with exit code $($process.ExitCode)"
  }
}
# The isolated variant installs to and uninstalls from a temporary directory, so
# it must never repoint or delete the customer's real notification identity.
function Get-NotificationIdentity {
  $key = 'HKCU:\Software\Classes\AppUserModelId\com.zihao.my-agent-runner'
  if (!(Test-Path $key)) { return '<absent>' }
  $values = Get-ItemProperty $key
  return "$($values.DisplayName)|$($values.ShowInSettings)|$($values.IconUri)"
}
function Assert-NotificationIdentityUnchanged([string]$When) {
  if ((Get-NotificationIdentity) -ne $identityBefore) {
    throw "The isolated $When changed the customer's notification identity."
  }
  Write-Host "PASS: isolated $When leaves the notification identity alone"
}
try {
  New-Item -ItemType Directory -Force $work, "$work\local", "$work\roaming", "$work\tmp", $data | Out-Null
  Set-Content "$data\customer-data.txt" 'preserve-across-upgrade-and-uninstall'
  # Restrict the new process's tool lookup: an existing host rg must not mask
  # the app-local one in the packaged exe's runtime PATH.
  $env:LOCALAPPDATA = "$work\local"
  $env:APPDATA = "$work\roaming"
  $env:TEMP = "$work\tmp"
  $env:TMP = "$work\tmp"
  $env:PATH = $env:SystemRoot + '\system32;' + $env:SystemRoot
  $env:MY_AGENT_RUNNER_TEST_APP_DATA = "$work\local\My Agent Runner"
  $identityBefore = Get-NotificationIdentity

  # A common customer mistake is downloading Setup.exe into the folder they
  # then choose as the destination. It must fail visibly instead of reporting
  # success and leaving a shortcut whose target does not exist.
  New-Item -ItemType Directory -Force $install | Out-Null
  Set-Content "$install\foreign-file.txt" 'not-an-existing-runner-installation'
  $download = New-Item -ItemType Directory "$work\download folder"
  $downloadedSetup = Join-Path $download.FullName (Split-Path $Setup -Leaf)
  Copy-Item $Setup $downloadedSetup
  $blockedTarget = Start-Process $downloadedSetup -WorkingDirectory $work -ArgumentList @(
    '/VERYSILENT', '/SUPPRESSMSGBOXES', '/NORESTART',
    '/RUNNER_ISOLATED_TEST=1', "/DIR=`"$install`"") -Wait -PassThru
  if ($blockedTarget.ExitCode -eq 0) { throw 'Setup reported success for a nonempty, non-Runner target directory.' }
  if (Test-Path "$install\my-agent-runner.exe") { throw 'Setup modified a nonempty, non-Runner target directory.' }
  $blockedLogs = @(Get-ChildItem $download.FullName -Filter '*.log' -File)
  if ($blockedLogs.Count -ne 1 -or !(Select-String -LiteralPath $blockedLogs[0].FullName -SimpleMatch 'not a My Agent Runner installation' -Quiet)) {
    throw 'Setup did not save the failure reason in a default log next to the installer.'
  }
  Remove-Item $install -Recurse -Force
  Write-Host 'PASS: nonempty non-Runner destination is rejected and logged next to Setup without /LOG'

  # Inno Setup does not treat a nonzero [Run] exit as fatal by itself. Verify
  # that the code-driven client step propagates a replacement failure.
  $failedInstall = Join-Path $work 'failed\My Agent Runner'
  $failedLog = Join-Path $work 'client-failure.log'
  $failedSetup = Start-Process $Setup -ArgumentList @('/VERYSILENT', '/SUPPRESSMSGBOXES', '/NORESTART',
    '/RUNNER_ISOLATED_TEST=1', '/RUNNER_TEST_FAIL_BEFORE_PROMOTION=1',
    "/DIR=`"$failedInstall`"", "/LOG=`"$failedLog`"") -Wait -PassThru
  if ($failedSetup.ExitCode -eq 0) { throw 'Setup hid the install-client failure.' }
  if (Test-Path "$failedInstall\my-agent-runner.exe") { throw 'Failed Setup left an installed executable.' }
  Write-Host 'PASS: install-client failure makes Setup fail'

  Run-Setup
  foreach ($name in @('my-agent-runner.exe', 'bin\rg.exe', 'resources\runner-ui.js',
                      'libcrypto-3-x64.dll', 'libssl-3-x64.dll')) {
    if (!(Test-Path "$install\$name")) { throw "Installer did not produce $name" }
  }
  if (Test-Path $backup) { throw 'First install unexpectedly made a backup.' }
  if ((& "$install\bin\rg.exe" --version | Select-Object -First 1) -notmatch '^ripgrep 15\.1\.0') {
    throw 'Bundled rg failed.'
  }
  Write-Host 'PASS: offline first install with bundled rg and complete native payload'
  Assert-NotificationIdentityUnchanged 'install'
  $shortcut = "$work\installed\.my-agent-runner-setup\My Agent Runner.lnk"
  if (!(Test-Path $shortcut)) { throw 'First install did not create the default Start Menu shortcut.' }
  $shell = New-Object -ComObject WScript.Shell
  if (![IO.Path]::GetFullPath($shell.CreateShortcut($shortcut).TargetPath).Equals(
      [IO.Path]::GetFullPath("$install\my-agent-runner.exe"), [StringComparison]::OrdinalIgnoreCase)) {
    throw 'Start Menu shortcut does not target the installed Runner.'
  }
  $shellApplication = New-Object -ComObject Shell.Application
  $shortcutItem = $shellApplication.NameSpace((Split-Path $shortcut)).ParseName((Split-Path $shortcut -Leaf))
  if ($shortcutItem.ExtendedProperty('System.AppUserModel.ID') -ne 'com.zihao.my-agent-runner') {
    throw 'Start Menu shortcut does not carry the Runner AppUserModelID required by Windows Toast.'
  }
  Write-Host 'PASS: first install creates a searchable, Toast-capable Start Menu shortcut by default'

  $marker = "$install\upgrade-marker.txt"
  Set-Content $marker 'old-program'
  $beforeDataHash = (Get-FileHash "$data\customer-data.txt").Hash
  Run-Setup @('/MERGETASKS=!startmenuicon')
  if (Test-Path $marker) { throw 'New program files were mixed with the old program directory.' }
  if ((Get-Content "$backup\upgrade-marker.txt") -ne 'old-program') { throw 'Previous program recovery copy missing.' }
  if ((Get-FileHash "$data\customer-data.txt").Hash -ne $beforeDataHash) { throw 'Customer data changed during upgrade.' }
  if (Test-Path $shortcut) { throw 'Explicitly disabled Start Menu shortcut was not removed.' }
  Write-Host 'PASS: manual upgrade replaces programs and preserves data'
  Write-Host 'PASS: installer honors an explicit Start Menu shortcut opt-out'
  Assert-NotificationIdentityUnchanged 'upgrade'

  # The old checkedonce configuration persisted a deselected task forever and
  # every later upgrade deleted the searchable entry. Each new install should
  # default the shortcut on again while still honoring an explicit opt-out.
  Run-Setup
  if (!(Test-Path $shortcut)) { throw 'Upgrade inherited a stale disabled Start Menu shortcut task.' }
  Write-Host 'PASS: next upgrade restores the default searchable Start Menu shortcut'

  $running = Start-Process "$install\my-agent-runner.exe" -ArgumentList '--preview', '--data-dir', "`"$work\preview`"" -PassThru
  try {
    $blocked = Start-Process $Setup -ArgumentList @('/VERYSILENT', '/SUPPRESSMSGBOXES', '/NORESTART',
      '/RUNNER_ISOLATED_TEST=1', "/DIR=`"$install`"") -PassThru
    if (!$blocked.WaitForExit(15000)) {
      $blocked.Kill()
      throw 'Installer did not promptly refuse a running target.'
    }
    if ($blocked.ExitCode -eq 0) { throw 'Installer replaced a running target.' }
    if ((Get-FileHash "$install\my-agent-runner.exe").Hash -ne
        (Get-FileHash "$project\dist\My Agent Runner\my-agent-runner.exe").Hash) { throw 'Running target was modified.' }
    if (!$running.HasExited) { Write-Host 'PASS: running target is refused without termination or replacement' }
    else { throw 'Target unexpectedly exited during running-process check.' }
  } finally {
    # This is the isolated preview launched above, never the installed Runner.
    # The dedicated preview test below exercises the graceful native Quit path.
    if (!$running.HasExited) {
      $running.Kill()
      $running.WaitForExit()
    }
  }

  # Simulate an incomplete payload at the shared install boundary. The old
  # program directory must remain untouched on any pre-replacement failure.
  $beforeHash = (Get-FileHash "$install\my-agent-runner.exe").Hash
  $broken = Join-Path $work 'broken-package'
  Copy-Item $install $broken -Recurse
  Remove-Item "$broken\resources\runner-ui.js"
  $failed = $false
  try { & "$project\install-client.ps1" -PackageDirectory $broken -InstallDirectory $install }
  catch { $failed = $true }
  if (!$failed) { throw 'Incomplete package was accepted.' }
  if ((Get-FileHash "$install\my-agent-runner.exe").Hash -ne $beforeHash) { throw 'Failed replacement damaged the previous program.' }
  if ((Get-FileHash "$data\customer-data.txt").Hash -ne $beforeDataHash) { throw 'Failed replacement damaged customer data.' }
  Write-Host 'PASS: failed replacement preserves old programs and data'

  # Inject a failure after retaining the old directory but before promoting the
  # staged package. The swap helper must restore the complete old directory.
  $rollbackPackage = Join-Path $work 'rollback-package'
  Copy-Item $install $rollbackPackage -Recurse
  $oldPackageMarker = Join-Path $install 'rollback-old-program.txt'
  Set-Content $oldPackageMarker 'old-program-survives'
  $failed = $false
  try {
    & "$project\install-client.ps1" -PackageDirectory $rollbackPackage -InstallDirectory $install -TestFailBeforePromotion
  }
  catch { $failed = $true }
  if (!$failed) { throw 'Expected pre-promotion failure did not occur.' }
  if ((Get-Content $oldPackageMarker) -ne 'old-program-survives') { throw 'Rollback did not restore the old program directory.' }
  if (Test-Path $backup) { throw 'Rollback left an unexpected recovery directory.' }
  Write-Host 'PASS: pre-promotion failure restores the complete previous program'
  Remove-Item $oldPackageMarker

  # Native host smoke with only system PATH; no login or live Server is used.
  $env:MY_AGENT_RUNNER_TEST = '1'
  & "$project\test-preview.ps1" -Binary "$install\my-agent-runner.exe" -Log "$work\local\My Agent Runner\Logs\runner.log" -RequireBundledTools
  if ($LASTEXITCODE -ne 0) { throw 'Packaged preview verification failed.' }
  Remove-Item Env:MY_AGENT_RUNNER_TEST -ErrorAction SilentlyContinue

  $uninstaller = (Get-ChildItem "$work\installed\.my-agent-runner-setup\unins*.exe" -ErrorAction Stop |
    Select-Object -First 1).FullName
  $uninstallLog = Join-Path $work 'uninstall.log'
  $uninstalled = Start-Process $uninstaller -ArgumentList '/VERYSILENT', '/SUPPRESSMSGBOXES', '/NORESTART',
    "/LOG=`"$uninstallLog`"" -Wait -PassThru
  if ($uninstalled.ExitCode -ne 0) {
    if (Test-Path $uninstallLog) { Get-Content $uninstallLog }
    throw "Isolated uninstall failed: $($uninstalled.ExitCode)"
  }
  if (Test-Path "$install\my-agent-runner.exe") { throw 'Uninstall left the program executable.' }
  if (Test-Path $backup) { throw 'Uninstall left the previous program recovery copy.' }
  if (Test-Path $shortcut) { throw 'Uninstall left the Start Menu shortcut.' }
  if ((Get-FileHash "$data\customer-data.txt").Hash -ne $beforeDataHash) { throw 'Uninstall changed customer data.' }
  Write-Host 'PASS: uninstall removes programs and shortcut while preserving customer data'
  Assert-NotificationIdentityUnchanged 'uninstall'
  Write-Host "PASS: isolated install/upgrade verification completed: $Setup"
} finally {
  foreach ($entry in $oldEnv.GetEnumerator()) {
    [Environment]::SetEnvironmentVariable($entry.Key, $entry.Value, 'Process')
  }
  Remove-Item Env:MY_AGENT_RUNNER_TEST -ErrorAction SilentlyContinue
  Remove-Item 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\{F410AC34-FE5D-475E-84DC-26C6881BFB23}_is1' -Recurse -Force -ErrorAction SilentlyContinue
  Remove-Item $work -Recurse -Force -ErrorAction SilentlyContinue
}
