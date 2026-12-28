param([Parameter(Mandatory=$true)][string]$InstallDirectory)
$ErrorActionPreference = 'Stop'
if (Test-Path -LiteralPath "$($InstallDirectory.TrimEnd('\')).desktop-update\pending.json") { exit 21 }
$target = [IO.Path]::GetFullPath((Join-Path $InstallDirectory 'my-agent-runner.exe'))
$running = @(Get-CimInstance Win32_Process -Filter "Name = 'my-agent-runner.exe'" -ErrorAction Stop |
  Where-Object { $_.ExecutablePath -and
    [IO.Path]::GetFullPath($_.ExecutablePath).Equals($target, [StringComparison]::OrdinalIgnoreCase) })
if ($running.Count) { exit 20 }
exit 0
