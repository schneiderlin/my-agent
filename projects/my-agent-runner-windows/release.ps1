param([Parameter(Mandatory)][string]$Version)
$ErrorActionPreference = 'Stop'
$repo = Split-Path (Split-Path $PSScriptRoot)
Push-Location $repo
try {
  if ($Version -ne 'renew') {
    $vs = & "${env:ProgramFiles(x86)}\Microsoft Visual Studio\Installer\vswhere.exe" -latest -products '*' -requires Microsoft.VisualStudio.Component.VC.Tools.x86.x64 -property installationPath
    if (!$vs) { throw 'Visual Studio x64 build tools required.' }
    cmd /c "call `"$vs\VC\Auxiliary\Build\vcvars64.bat`" >nul && set" | ForEach-Object {
      if ($_ -match '^([^=]+)=(.*)$') { [Environment]::SetEnvironmentVariable($Matches[1], $Matches[2], 'Process') }
    }
    if ($LASTEXITCODE) { throw 'Cannot activate the x64 developer shell.' }
    if (!$env:GRAALVM_HOME) { $env:GRAALVM_HOME = "$repo\.runtime\graalvm" }
    if (!(Test-Path "$env:GRAALVM_HOME\bin\native-image.cmd")) { throw 'Set GRAALVM_HOME to GraalVM 25.' }
    if (!$env:RUSTUP_TOOLCHAIN) { $env:RUSTUP_TOOLCHAIN = '1.98.0' }
  }
  if (Test-Path '.runtime\jdk\bin\java.exe') { $env:JAVA_HOME = "$repo\.runtime\jdk" }
  if (Test-Path '.runtime\clj-config') { $env:CLJ_CONFIG = "$repo\.runtime\clj-config" }
  if (Test-Path '.runtime\baml') { $env:SYNAPSE_BAML_FORK_ROOT = "$repo\.runtime\baml" }
  $env:PATH = "$env:JAVA_HOME\bin;$repo\.runtime;$repo\.runtime\venv\Scripts;$env:SystemRoot\System32\OpenSSH;$env:USERPROFILE\scoop\shims;$env:PATH"
  if ($Version -eq 'renew') {
    $log = "$env:USERPROFILE\.my-agent-release\renew.log"
    "$(Get-Date -Format o) renewing" | Out-File $log -Append
    try {
      $cli = (Get-Command clojure.exe -ErrorAction Stop).Source
      & $cli -M:windows-test:windows-release renew *>> $log
    } catch {
      $_.Exception.Message | Out-File $log -Append
      throw
    }
  } else {
    & clojure.exe -M:windows-test:windows-release $Version
  }
  exit $LASTEXITCODE
} finally { Pop-Location }
