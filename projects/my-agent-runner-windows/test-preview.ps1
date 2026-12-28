param(
  [string]$Binary = "$PSScriptRoot\dist\My Agent Runner\my-agent-runner.exe",
  [string]$Shortcut,
  [string]$Log,
  [switch]$RequireBundledTools
)
$ErrorActionPreference = 'Stop'
$binaryPath = [IO.Path]::GetFullPath($Binary)
& "$PSScriptRoot\assert-not-running.ps1" -InstallDirectory (Split-Path $binaryPath -Parent)
if ($LASTEXITCODE -ne 0) { throw 'The target Runner instance is already running. Use normal Quit before testing.' }
Add-Type @'
using System;
using System.Runtime.InteropServices;
public static class RunnerTest {
  public delegate bool EnumProc(IntPtr hwnd, IntPtr arg);
  [DllImport("user32")] public static extern bool EnumWindows(EnumProc fn, IntPtr arg);
  [DllImport("user32", CharSet=CharSet.Unicode)] public static extern int GetClassName(IntPtr hwnd, System.Text.StringBuilder text, int size);
  [DllImport("user32")] public static extern uint GetWindowThreadProcessId(IntPtr hwnd, out uint pid);
  [DllImport("user32", CharSet=CharSet.Unicode)] public static extern uint RegisterWindowMessage(string name);
  [DllImport("user32")] public static extern IntPtr SendMessage(IntPtr hwnd, uint msg, IntPtr wp, IntPtr lp);
}
'@
function Find-Tray($ProcessId) {
  $script:found = [IntPtr]::Zero
  $callback = [RunnerTest+EnumProc]{ param($hwnd, $arg)
    [uint32]$owner = 0
    [void][RunnerTest]::GetWindowThreadProcessId($hwnd, [ref]$owner)
    $name = [Text.StringBuilder]::new(256)
    [void][RunnerTest]::GetClassName($hwnd, $name, 256)
    if ($owner -eq $ProcessId -and $name.ToString() -eq 'MyAgentRunnerTray') { $script:found = $hwnd }
    return $true
  }
  [void][RunnerTest]::EnumWindows($callback, [IntPtr]::Zero)
  return $script:found
}
$log = if ($Log) { $Log } else { Join-Path $env:LOCALAPPDATA 'My Agent Runner\Logs\runner.log' }
$previousLength = if (Test-Path $log) { (Get-Item $log).Length } else { 0 }
$data = Join-Path ([IO.Path]::GetTempPath()) ("runner-preview-" + [guid]::NewGuid())
$oldTest = $env:MY_AGENT_RUNNER_TEST
$clipboard = Get-Clipboard -Raw
$env:MY_AGENT_RUNNER_TEST = '1'
$process = $null
try {
  $arguments = @('--preview', '--data-dir', "`"$data`"")
  if ($Shortcut) {
    # ShellExecute the real Start menu link, keeping its configured CWD.
    $process = Start-Process -FilePath (Resolve-Path $Shortcut) -ArgumentList $arguments -PassThru
  } else {
    # Deliberately use a different CWD to catch relative assets/native DLL loading.
    $process = Start-Process -FilePath (Resolve-Path $Binary) -ArgumentList $arguments -WorkingDirectory $env:TEMP -PassThru
  }
  $deadline = (Get-Date).AddSeconds(30)
  do {
    Start-Sleep -Milliseconds 200
    if ($process.HasExited) { throw "Preview exited before ready: $($process.ExitCode)" }
    $tray = Find-Tray $process.Id
    # Only accept this launch's evidence, not a previous successful run.
    $text = ''
    if (Test-Path $log) {
      $stream = [IO.File]::Open($log, [IO.FileMode]::Open, [IO.FileAccess]::Read, [IO.FileShare]::ReadWrite)
      try {
        $stream.Position = if ($stream.Length -lt $previousLength) { 0 } else { $previousLength }
        $reader = [IO.StreamReader]::new($stream, [Text.Encoding]::UTF8)
        $text = $reader.ReadToEnd()
      } finally { $stream.Dispose() }
    }
  } until (($tray -ne [IntPtr]::Zero -and $text -match '"bridge":true,"rendered":true') -or (Get-Date) -gt $deadline)
  if ($tray -eq [IntPtr]::Zero -or $text -notmatch '"bridge":true,"rendered":true') { throw "Bridge/UI not ready. Log: $text" }
  if ($text -notmatch '"runtime-idle":true') { throw 'Preview started a runtime, connection or singleton lock' }
  Write-Host 'PASS: packaged exe / JS -> Jolt -> JS state / shared UI rendered'
  if ($RequireBundledTools) {
    $expectedBin = Join-Path (Split-Path (Resolve-Path $Binary)) 'bin'
    $expectedRg = Join-Path $expectedBin 'rg.exe'
    $reports = [regex]::Matches($text, '\[desktop-test\] (\{.*\})')
    $report = if ($reports.Count) { $reports[$reports.Count - 1].Groups[1].Value | ConvertFrom-Json }
    if (!$report -or !$report.'bundled-tools'.rg -or
        ![IO.Path]::GetFullPath($report.'bundled-tools'.rg).Equals(
          [IO.Path]::GetFullPath($expectedRg), [StringComparison]::OrdinalIgnoreCase)) {
      throw 'The packaged Runner process did not select its app-local rg.'
    }
    Write-Host 'PASS: app-local tools visible in the real Runner process'
  }
  $packageDirectory = Split-Path (Resolve-Path $Binary)
  foreach ($name in @('webview.dll', 'desktop_shell.dll', 'libcrypto-3-x64.dll', 'libssl-3-x64.dll', 'msvcp140.dll', 'vcruntime140.dll')) {
    $module = $process.Modules | Where-Object { $_.ModuleName -eq $name }
    if (!$module -or (Split-Path $module.FileName) -ne $packageDirectory) { throw "Not loaded from package: $name" }
    Write-Host "PASS: app-local DLL $($module.FileName)"
  }
  if ((Get-Clipboard -Raw).TrimEnd("`r", "`n") -ne ('Runner ' + [char]0x4e2d + [char]0x6587 + ' bridge')) { throw 'Unicode clipboard round-trip failed' }
  Write-Host 'PASS: Unicode native clipboard'
  $message = [RunnerTest]::RegisterWindowMessage('MyAgentRunner.Test')
  foreach ($case in @(@(0,3,'visible + tray'), @(1,2,'WM_CLOSE hides'), @(3,2,'TaskbarCreated re-adds while hidden'), @(2,3,'tray Open restores'), @(5,3,'offscreen window restored into work area'), @(6,2,'per-monitor DPI aware'))) {
    $result = [RunnerTest]::SendMessage($tray, $message, [IntPtr]$case[0], [IntPtr]::Zero).ToInt32()
    if ($result -ne $case[1]) { throw "$($case[2]): expected $($case[1]), got $result" }
    Write-Host "PASS: $($case[2])"
  }
  [void][RunnerTest]::SendMessage($tray, $message, [IntPtr]1, [IntPtr]::Zero)
  [void][RunnerTest]::SendMessage($tray, [RunnerTest]::RegisterWindowMessage('MyAgentRunner.Open'), [IntPtr]::Zero, [IntPtr]::Zero)
  $state = [RunnerTest]::SendMessage($tray, $message, [IntPtr]0, [IntPtr]::Zero).ToInt32()
  if ($state -ne 3) { throw "second-launch Open message: expected 3, got $state" }
  Write-Host 'PASS: second-launch Open message restores the existing window without a runtime callback'
  if (Test-Path "$data\servers") { throw 'Preview created runtime profiles' }
  [void][RunnerTest]::SendMessage($tray, $message, [IntPtr]4, [IntPtr]::Zero)
  if (!$process.WaitForExit(10000)) { throw 'Tray Quit failed to exit' }
  if ($process.ExitCode -ne 0) { throw "Quit exit code $($process.ExitCode)" }
  Write-Host 'PASS: Quit clean exit (0); preview did not create runtime profiles'
} finally {
  $env:MY_AGENT_RUNNER_TEST = $oldTest
  if ($null -ne $clipboard) { Set-Clipboard -Value $clipboard }
  if ($process -and !$process.HasExited) {
    $cleanupDeadline = (Get-Date).AddSeconds(5)
    do {
      $tray = Find-Tray $process.Id
      if ($tray -ne [IntPtr]::Zero -or $process.HasExited) { break }
      Start-Sleep -Milliseconds 100
    } until ((Get-Date) -gt $cleanupDeadline)
    if ($tray -ne [IntPtr]::Zero) { [void][RunnerTest]::SendMessage($tray, [RunnerTest]::RegisterWindowMessage('MyAgentRunner.Test'), [IntPtr]4, [IntPtr]::Zero) }
    if (!$process.WaitForExit(5000)) { $process.Kill(); $process.WaitForExit() }
  }
  if (Test-Path $data) { Remove-Item $data -Recurse -Force }
}
