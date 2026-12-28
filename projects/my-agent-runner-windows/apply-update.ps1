param(
  [Parameter(Mandatory=$true)][int]$RunnerPid,
  [Parameter(Mandatory=$true)][string]$InstallDirectory,
  [Parameter(Mandatory=$true)][string]$Payload
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$ProgressPreference = 'SilentlyContinue'
$log = Join-Path $PSScriptRoot 'install.log'
$stage = Join-Path $PSScriptRoot ('stage-' + [guid]::NewGuid().ToString('N'))
$executable = Join-Path $InstallDirectory 'my-agent-runner.exe'
$dataDir = Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
$restart = {
  $info = [Diagnostics.ProcessStartInfo]::new($executable)
  $info.WorkingDirectory = $InstallDirectory
  $info.Arguments = '--data-dir "' + ($dataDir -replace '(\\+)$', '$1$1') + '"'
  # Start directly so Windows returns launch errors without a shell dialog.
  $info.UseShellExecute = $false
  $info.CreateNoWindow = $true
  [Diagnostics.Process]::Start($info).Dispose()
}

$stopped = $false
try {
  Add-Content -LiteralPath $log "[update] Waiting for Runner PID $RunnerPid"
  $runner = Get-Process -Id $RunnerPid -ErrorAction SilentlyContinue
  if ($runner -and $runner.Path -eq $executable -and !$runner.WaitForExit(180000)) {
    throw 'Runner did not exit within three minutes.'
  }
  $stopped = $true

  Add-Type -AssemblyName System.IO.Compression.FileSystem
  [IO.Compression.ZipFile]::ExtractToDirectory($Payload, $stage)
  $package = Join-Path $stage 'My Agent Runner'
  foreach ($script in @('apply-update.ps1', 'install-client.ps1')) {
    if (!(Test-Path -LiteralPath (Join-Path $package "resources\$script") -PathType Leaf)) {
      throw "Incomplete update ZIP: missing $script."
    }
  }
  # The existing shortcut and notification identity still target the same path.
  & (Join-Path $PSScriptRoot 'install-client.ps1') -PackageDirectory $package `
    -InstallDirectory $InstallDirectory -SkipNotificationIdentity -AfterPromotion $restart
} catch {
  Add-Content -LiteralPath $log ('[update] Failed: ' + $_.Exception.Message)
  if ($stopped) {
    try { & $restart } catch { Add-Content -LiteralPath $log ('[update] Relaunch failed: ' + $_.Exception.Message) }
  }
  exit 1
} finally {
  if (Test-Path -LiteralPath $stage) { Remove-Item -LiteralPath $stage -Recurse -Force -ErrorAction SilentlyContinue }
}

Remove-Item -LiteralPath $Payload, (Join-Path $PSScriptRoot 'meta.edn') -Force -ErrorAction SilentlyContinue
Add-Content -LiteralPath $log '[update] Done'
