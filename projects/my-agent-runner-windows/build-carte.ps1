param([string]$Babashka = 'bb', [string]$Carte, [string]$Target = 'setup', [string]$TrustedRunnerSha256)
$ErrorActionPreference = 'Stop'
$repo = Split-Path (Split-Path $PSScriptRoot)
if (!$Carte) { $Carte = "$(Split-Path $repo)\build-a-la-carte\bin\carte" }
Push-Location $repo
try {
  if ($env:VSCMD_ARG_TGT_ARCH -ne 'x64') {
    $vs = & "${env:ProgramFiles(x86)}\Microsoft Visual Studio\Installer\vswhere.exe" -latest -products '*' -requires Microsoft.VisualStudio.Component.VC.Tools.x86.x64 -property installationPath
    cmd /c "call `"$vs\VC\Auxiliary\Build\vcvars64.bat`" >nul && set" | ForEach-Object {
      if ($_ -match '^([^=]+)=(.*)$') { [Environment]::SetEnvironmentVariable($matches[1], $matches[2], 'Process') }
    }
    if ($LASTEXITCODE) { throw 'Cannot initialize Visual Studio x64 tools' }
  }
  if (Test-Path .runtime\jdk) { $env:JAVA_HOME = "$repo\.runtime\jdk" }
  if (Test-Path .runtime\graalvm) { $env:GRAALVM_HOME = "$repo\.runtime\graalvm" }
  if (!$env:SYNAPSE_BAML_FORK_ROOT) { $env:SYNAPSE_BAML_FORK_ROOT = "$repo\.runtime\baml" }
  $env:CLJ_CONFIG = "$repo\.runtime\clj-config"
  $env:RUSTUP_TOOLCHAIN = '1.98.0'
  $env:PATH = "$env:JAVA_HOME\bin;$repo\.runtime;$repo\.runtime\venv\Scripts;$env:SystemRoot\System32\OpenSSH;$HOME\scoop\shims;$env:PATH"
  $options = @($Target)
  if ($TrustedRunnerSha256) { $options += $TrustedRunnerSha256 }
  & $Babashka $Carte build --once windows @options
  if ($LASTEXITCODE) { throw 'Windows Carte build failed' }
} finally { Pop-Location }
