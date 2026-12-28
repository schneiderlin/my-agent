param(
  [string]$InnoSetup = 'iscc',
  [string]$UninstallDataDir = '{localappdata}\Programs\.my-agent-runner-setup',
  [switch]$IsolatedTest,
  [switch]$Desktop,
  [string]$DesktopSource,
  [string]$DesktopPublicKey,
  [switch]$Slim,
  [switch]$SkipDependencies
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$project = $PSScriptRoot
$started = Get-Date
if ($Desktop -and $Slim) {
  $bootstrap = "$project\.runtime\offline\MicrosoftEdgeWebview2Setup.exe"
  if (!(Test-Path $bootstrap) -and !$SkipDependencies) {
    [void][IO.Directory]::CreateDirectory((Split-Path $bootstrap))
    Invoke-WebRequest -UseBasicParsing 'https://go.microsoft.com/fwlink/p/?LinkId=2124703' -OutFile $bootstrap
  }
  $sig = Get-AuthenticodeSignature -LiteralPath $bootstrap
  if ($sig.Status -ne 'Valid' -or $sig.SignerCertificate.Subject -notmatch '^CN=Microsoft Corporation, O=Microsoft Corporation,') {
    throw 'Expected a Microsoft-signed WebView2 bootstrapper.'
  }
}
if ($IsolatedTest -and !$PSBoundParameters.ContainsKey('UninstallDataDir')) {
  $UninstallDataDir = '{localappdata}\My Agent Runner Isolated Test\setup'
}
if (!$SkipDependencies -and !$Slim) {
  & "$project\prepare-offline-dependencies.ps1"
  if ($LASTEXITCODE -ne 0) { throw 'Offline dependency preparation failed.' }
}
foreach ($path in @('my-agent-runner.exe', 'webview.dll', 'desktop_shell.dll',
                    'libcrypto-3-x64.dll', 'libssl-3-x64.dll')) {
  if (!(Test-Path "$project\dist\My Agent Runner\$path")) {
    throw "Build the application first with bb my-agent-runner:build-windows; missing $path"
  }
}
if (!$Slim) {
  $webView2 = '.runtime\offline\MicrosoftEdgeWebView2RuntimeInstallerX64.exe'
  if (!(Test-Path "$project\$webView2")) { throw "Missing offline input: $webView2" }
}
# The Jolt boot executable has no PE version resource; the application's
# version is authoritative and the generated setup records it independently.
$versionFile = Join-Path $project '.runtime\runner-app-version.txt'
if (!(Test-Path $versionFile)) { throw 'Build the application first; the package version is missing.' }
$appVersion = (Get-Content $versionFile -Raw).Trim()
if ($appVersion -notmatch '^\d+\.\d+\.\d+$') { throw 'Invalid Runner app-version in build metadata.' }
$InnoSetup = (Get-Command $InnoSetup -ErrorAction Stop).Source
$definitions = @("/DAppVersion=$appVersion", "/DUninstallDataDir=$UninstallDataDir")
if (!$Desktop -and ($DesktopSource -or $DesktopPublicKey)) { throw 'Desktop channel requires -Desktop.' }
if ($IsolatedTest) { $definitions += '/DIsolatedTest' }
if ($Slim) { $definitions += '/DSlimInstaller' }
if ($Desktop) {
  . "$project\desktop-package.ps1"
  $package = "$project\.runtime\setup-$([guid]::NewGuid().ToString('N'))"
  try {
    $null = New-DesktopPackage $package $appVersion $DesktopSource $DesktopPublicKey $IsolatedTest
    & $InnoSetup @definitions '/DDesktopBundle' "/DDesktopPackage=$package" "$project\installer.iss"
  } finally { if (Test-Path $package) { Remove-Item $package -Recurse -Force } }
} else {
  & $InnoSetup @definitions "$project\installer.iss"
}
if ($LASTEXITCODE -ne 0) { throw "Inno Setup compilation failed ($LASTEXITCODE)." }
$suffix = if ($Slim) { '-slim' } else { '' }
if ($IsolatedTest) { $suffix += '-isolated-test' }
$product = if ($Desktop) { 'MyAgentDesktop' } else { 'MyAgentRunner' }
$setup = Get-Item "$project\dist\$product-Setup-$appVersion-windows-x64$suffix.exe"
if (!$setup -or !$setup.Length -or $setup.LastWriteTime -lt $started) {
  throw 'Inno Setup did not produce a new, nonempty installer.'
}
Write-Host "Installer: $($setup.FullName)"
Get-FileHash $setup.FullName -Algorithm SHA256
