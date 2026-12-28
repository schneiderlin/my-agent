# Downloads are a packaging-time operation. Setup.exe never downloads anything.
param([switch]$Force)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$project = $PSScriptRoot
$cache = Join-Path $project '.runtime\offline'
$manifest = Get-Content "$project\offline-dependencies.edn" -Raw
function Field([string]$Name, [string]$Key) {
  $pattern = '(?m):' + [regex]::Escape($Name) + '\s*\{[^}]*:' + $Key + '\s+"([^"]+)"'
  if ($manifest -notmatch $pattern) { throw "Missing offline dependency field: $Name $Key" }
  $Matches[1]
}
function Fetch([string]$Name, [string]$FileName) {
  $target = Join-Path $cache $FileName
  $expected = Field $Name 'sha256'
  if (!$Force -and (Test-Path $target) -and
      (Get-FileHash $target -Algorithm SHA256).Hash.ToLowerInvariant() -eq $expected) { return $target }
  $url = Field $Name 'url'
  $download = "$target.$([guid]::NewGuid().ToString('N')).download"
  $ProgressPreference = 'SilentlyContinue'
  Invoke-WebRequest -UseBasicParsing $url -OutFile $download -TimeoutSec 300
  $actual = (Get-FileHash $download -Algorithm SHA256).Hash.ToLowerInvariant()
  if ($actual -ne $expected) { throw "Checksum mismatch for $Name`: expected $expected, got $actual" }
  [IO.File]::Copy($download, $target, $true)
  Remove-Item $download -Force
  return $target
}
New-Item -ItemType Directory -Force $cache | Out-Null
$rgZip = Fetch 'ripgrep' 'ripgrep.zip'
$webView = Fetch 'webview2' 'MicrosoftEdgeWebView2RuntimeInstallerX64.exe'
$openSslMsi = Fetch 'openssl' ('OpenSSL-' + (Field 'openssl' 'version') + '.exe')
$rgDir = Join-Path $cache 'ripgrep'
if (!(Test-Path "$rgDir\rg.exe")) {
  $extract = Join-Path $cache 'ripgrep-extract'
  Remove-Item $extract -Recurse -Force -ErrorAction SilentlyContinue
  Expand-Archive $rgZip $extract
  New-Item -ItemType Directory -Force $rgDir | Out-Null
  $root = Get-ChildItem $extract -Directory | Select-Object -First 1
  Copy-Item "$($root.FullName)\rg.exe" $rgDir
  Copy-Item "$($root.FullName)\LICENSE-MIT" $rgDir
  Copy-Item "$($root.FullName)\UNLICENSE" $rgDir
  Remove-Item $extract -Recurse -Force
}
if ((& "$rgDir\rg.exe" --version | Select-Object -First 1) -notmatch ('^ripgrep ' + [regex]::Escape((Field 'ripgrep' 'version')))) {
  throw 'Downloaded rg.exe does not match the pinned version.'
}
$openSslDir = Join-Path $cache 'openssl'
if (!(Test-Path "$openSslDir\libssl-3-x64.dll")) {
  $extract = Join-Path $cache 'openssl-extract'
  Remove-Item $extract -Recurse -Force -ErrorAction SilentlyContinue
  New-Item -ItemType Directory -Force $extract | Out-Null
  $innoUnp = (Get-Command 'innounp' -ErrorAction Stop).Source
  & $innoUnp -x -m "-d$extract" $openSslMsi | Out-Null
  if ($LASTEXITCODE -ne 0) { throw "OpenSSL portable extraction failed ($LASTEXITCODE)." }
  $ssl = Get-ChildItem $extract -Recurse -Filter 'libssl-3-x64.dll' | Select-Object -First 1
  if (!$ssl) { throw 'OpenSSL MSI did not contain the expected x64 DLLs.' }
  New-Item -ItemType Directory -Force $openSslDir | Out-Null
  Copy-Item "$($ssl.DirectoryName)\libcrypto-3-x64.dll" $openSslDir
  Copy-Item $ssl.FullName $openSslDir
  $license = Get-ChildItem $extract -Recurse -File |
    Where-Object { $_.Name -match '^(license|licence|acknowledgements)(\.|$)' } |
    Select-Object -First 1
  if (!$license) { throw 'OpenSSL MSI did not contain a LICENSE/NOTICE file.' }
  Copy-Item $license.FullName "$openSslDir\LICENSE$($license.Extension)"
  Remove-Item $extract -Recurse -Force
}
Write-Host "OpenSSL: $openSslDir"
Write-Host "WebView2 offline installer: $webView"
Write-Host "ripgrep: $rgDir"
