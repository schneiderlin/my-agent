param(
  [string]$Jolt = 'jolt',
  [string]$OpenSslDirectory,
  [switch]$SkipUi,
  [switch]$UpdateZip
)
$ErrorActionPreference = 'Stop'
$project = $PSScriptRoot
$repo = Split-Path (Split-Path $project)
$runtime = Join-Path $project '.runtime'
$package = Join-Path $project 'dist\My Agent Runner'
$commit = '3ab4b5d722438fc8a13e6ca830c5e2372d19a01d'
$source = Get-Content "$repo\components\my-agent-runner\src\my_agent_runner\version.clj" -Raw
if ($source -notmatch '\(def version "([0-9]+\.[0-9]+\.[0-9]+)"\)') { throw 'Cannot read Runner app-version.' }
$appVersion = $Matches[1]
if ($UpdateZip -and !(Test-Path "$runtime\offline\ripgrep\rg.exe" -PathType Leaf)) {
  throw 'Run prepare-offline-dependencies.ps1 before building an update ZIP.'
}
New-Item -ItemType Directory -Force $runtime | Out-Null
Set-Content (Join-Path $runtime 'runner-app-version.txt') $appVersion -NoNewline
function Run([string]$Program, [string[]]$Arguments) {
  & $Program @Arguments
  if ($LASTEXITCODE -ne 0) { throw "$Program failed ($LASTEXITCODE): $Arguments" }
}
$Jolt = (Get-Command $Jolt -ErrorAction Stop).Source
if ((& $Jolt --version) -notmatch '^jolt v0\.8\.34$') { throw 'Use Jolt 0.8.34 for Windows.' }
Push-Location "$repo\components\my-agent-runner"
try { Run $Jolt @('-M:test', '-m', 'my-agent-runner.search-test') }
finally { Pop-Location }
if (!$OpenSslDirectory) { throw 'Pass -OpenSslDirectory with OpenSSL 3.5+ x64 DLLs and LICENSE/NOTICE files.' }
foreach ($dll in @('libcrypto-3-x64.dll', 'libssl-3-x64.dll')) {
  $version = [version](Get-Item (Join-Path $OpenSslDirectory $dll)).VersionInfo.ProductVersion
  if ($version.Major -ne 3 -or $version -lt [version]'3.5.0') {
    throw 'OpenSSL 3.5+ is required: older packages may not load the Windows certificate store.'
  }
}
$vswhere = "${env:ProgramFiles(x86)}\Microsoft Visual Studio\Installer\vswhere.exe"
$vs = & $vswhere -latest -products '*' -requires Microsoft.VisualStudio.Component.VC.Tools.x86.x64 -property installationPath
if (!$vs) { throw 'Visual Studio 2022 C++ x64 tools and Windows SDK are required.' }
$msvc = Get-ChildItem "$vs\VC\Tools\MSVC" -Directory | Sort-Object Name -Descending | Select-Object -First 1
$tools = Join-Path $msvc.FullName 'bin\Hostx64\x64'
# Only the generated package is replaced; persistent data is never installed here.
if (Test-Path $package) { Remove-Item $package -Recurse -Force }
New-Item -ItemType Directory -Force $runtime, "$runtime\native", "$package\resources", "$package\licenses" | Out-Null
$source = Join-Path $runtime 'webview'
if (!(Test-Path "$source\.git")) { Run git @('clone', '--no-checkout', 'https://github.com/webview/webview.git', $source) }
Run git @('-C', $source, 'fetch', '--depth', '1', 'origin', $commit)
Run git @('-C', $source, 'checkout', '--detach', $commit)
# Ignore unrelated inherited vcpkg settings; this build has no vcpkg dependency.
$oldToolchain = $env:CMAKE_TOOLCHAIN_FILE
try {
  Remove-Item Env:CMAKE_TOOLCHAIN_FILE -ErrorAction SilentlyContinue
  Run cmake @('-S', "$project\native", '-B', "$runtime\shell-build", '-G', 'Visual Studio 17 2022', '-A', 'x64',
    "-DWEBVIEW_SOURCE_DIR:PATH=$source")
  Run cmake @('--build', "$runtime\shell-build", '--config', 'Release', '--parallel')
} finally { $env:CMAKE_TOOLCHAIN_FILE = $oldToolchain }
foreach ($dll in @('webview.dll', 'desktop_shell.dll')) {
  Copy-Item "$runtime\shell-build\Release\$dll" "$runtime\native" -Force
  Copy-Item "$runtime\native\$dll" $package -Force
}
if (!$SkipUi) {
  Copy-Item "$project\package.json", "$project\package-lock.json" $runtime -Force
  Run npm.cmd @('ci', '--prefix', $runtime, '--ignore-scripts', '--no-audit', '--no-fund')
  Push-Location $project
  try {
    # ClojureTools needs PowerShell to parse -M:ui; a splatted string becomes a filename.
    clojure -M:ui -m shadow.cljs.devtools.cli --force-spawn release runner-desktop
    if ($LASTEXITCODE -ne 0) { throw "Runner UI release failed ($LASTEXITCODE)" }
  }
  finally { Pop-Location }
}
Copy-Item "$runtime\ui\main.js" "$package\resources\runner-ui.js" -Force
Copy-Item "$repo\components\my-agent-runner-ui\resources\public\my-agent-runner-ui\styles.css" "$package\resources\runner-ui.css" -Force
Copy-Item "$project\apply-update.ps1", "$project\install-client.ps1" "$package\resources" -Force

# ICO PNG payload preserves the existing P artwork, with no duplicate source image.
Add-Type -AssemblyName System.Drawing
$image = [System.Drawing.Image]::FromFile("$repo\projects\my-agent-runner-macos\assets\AppIcon.png")
$bitmap = New-Object System.Drawing.Bitmap($image, 256, 256)
$png = New-Object System.IO.MemoryStream
$bitmap.Save($png, [System.Drawing.Imaging.ImageFormat]::Png)
$ico = [System.IO.BinaryWriter]::new([System.IO.File]::Create("$runtime\AppIcon.ico"))
try {
  $ico.Write([uint16]0); $ico.Write([uint16]1); $ico.Write([uint16]1)
  $ico.Write([byte]0); $ico.Write([byte]0); $ico.Write([byte]0); $ico.Write([byte]0)
  $ico.Write([uint16]1); $ico.Write([uint16]32); $ico.Write([uint32]$png.Length); $ico.Write([uint32]22)
  $ico.Write($png.ToArray())
} finally { $ico.Dispose(); $png.Dispose(); $bitmap.Dispose(); $image.Dispose() }
# The Toast adapter's AppUserModelId registration points IconUri at this file.
Copy-Item "$runtime\AppIcon.ico" "$package\AppIcon.ico" -Force
Push-Location $project
try { Run $Jolt @('build', '-m', 'my-agent-runner.desktop', '-o', "$package\my-agent-runner.exe") }
finally { Pop-Location }
# Kernel is a standalone companion with the compiler retained for dynamic eval.
Push-Location "$repo\components\my-agent-runner"
try { Run $Jolt @('build', '--dev', '-m', 'my-agent-runner.kernel.main', '-o', "$package\my-agent-kernel.exe") }
finally { Pop-Location }
Run "$tools\editbin.exe" @('/SUBSYSTEM:WINDOWS', "$package\my-agent-kernel.exe")
Remove-Item "$package\my-agent-kernel.exe.build" -Recurse -Force -ErrorAction SilentlyContinue
Push-Location "$repo\projects\code-intelligence"
$oldCljConfig = $env:CLJ_CONFIG
try {
  if (Test-Path classes) { Remove-Item classes -Recurse -Force }
  New-Item -ItemType Directory classes | Out-Null
  # Isolate user deps without -Srepro, which drops the project deps in Windows PowerShell 5.1.
  $env:CLJ_CONFIG = Join-Path $runtime 'clj-config'
  Run 'clojure' @('-M', 'package.clj', "$package\intelligence", (Get-Command clj-kondo.exe).Source)
} finally {
  $env:CLJ_CONFIG = $oldCljConfig
  Pop-Location
}
Run python @("$repo\scripts\package-notices.py", "$package\licenses", "$package\resources\runner-ui.js")
# Keep the Jolt CRT entry point, change only the PE subsystem: no launcher/sidecar or console flash.
Run "$tools\editbin.exe" @('/SUBSYSTEM:WINDOWS', "$package\my-agent-runner.exe")
# EndUpdateResource discards the PE overlay. Jolt locates its boot
# relative to EOF: [boot][uint64 little-endian length][JOLTBOOT]. Preserve it.
$executable = "$package\my-agent-runner.exe"
$original = [IO.File]::ReadAllBytes($executable)
if ([Text.Encoding]::ASCII.GetString($original, $original.Length - 8, 8) -ne 'JOLTBOOT') { throw 'Missing Jolt boot trailer' }
$bootLength = [BitConverter]::ToUInt64($original, $original.Length - 16)
if (!$bootLength -or $bootLength -gt ($original.Length - 16)) { throw 'Invalid Jolt boot length' }
$bootOffset = [int]($original.Length - 16 - $bootLength)
$file = [IO.File]::Open($executable, [IO.FileMode]::Open, [IO.FileAccess]::Write)
try { $file.SetLength($bootOffset) } finally { $file.Dispose() }
Add-Type @'
using System;
using System.Runtime.InteropServices;
public static class RunnerResources {
  [DllImport("kernel32", CharSet=CharSet.Unicode, SetLastError=true)] public static extern IntPtr BeginUpdateResource(string file, bool delete);
  [DllImport("kernel32", SetLastError=true)] public static extern bool UpdateResource(IntPtr h, IntPtr type, IntPtr name, ushort lang, byte[] data, uint size);
  [DllImport("kernel32", SetLastError=true)] public static extern bool EndUpdateResource(IntPtr h, bool discard);
}
'@
$bytes = [IO.File]::ReadAllBytes("$runtime\AppIcon.ico")
$payload = $bytes[22..($bytes.Length-1)]
$group = [byte[]](0,0,1,0,1,0) + $bytes[6..17] + [byte[]](1,0)
$handle = [RunnerResources]::BeginUpdateResource("$package\my-agent-runner.exe", $false)
if ($handle -eq [IntPtr]::Zero) { throw 'BeginUpdateResource failed' }
$ok = [RunnerResources]::UpdateResource($handle, [IntPtr]3, [IntPtr]1, 0, $payload, $payload.Length)
$ok = $ok -and [RunnerResources]::UpdateResource($handle, [IntPtr]14, [IntPtr]1, 0, $group, $group.Length)
if (![RunnerResources]::EndUpdateResource($handle, !$ok) -or !$ok) { throw 'Icon resource update failed' }
$file = [IO.File]::Open($executable, [IO.FileMode]::Append, [IO.FileAccess]::Write)
try { $file.Write($original, $bootOffset, $original.Length - $bootOffset) } finally { $file.Dispose() }

foreach ($dll in @('libcrypto-3-x64.dll', 'libssl-3-x64.dll')) {
  Copy-Item (Join-Path $OpenSslDirectory $dll) $package -Force
}
$licenseFiles = @(Get-ChildItem $OpenSslDirectory -File | Where-Object { $_.Name -match '^(LICENSE|NOTICE)' })
if (!$licenseFiles.Count) { throw 'OpenSSL license/notice files are required in -OpenSslDirectory.' }
$licenseFiles | Copy-Item -Destination "$package\licenses" -Force
$crt = Get-ChildItem "$vs\VC\Redist\MSVC" -Directory |
  Where-Object { Test-Path "$($_.FullName)\x64\Microsoft.VC143.CRT" } |
  Sort-Object Name -Descending | Select-Object -First 1
if (!$crt) { throw 'MSVC x64 app-local redistributable CRT DLLs not found.' }
Copy-Item "$($crt.FullName)\x64\Microsoft.VC143.CRT\*.dll" $package -Force
Copy-Item "$source\LICENSE" "$package\licenses\webview-LICENSE" -Force
Copy-Item "$(Split-Path $Jolt)\LICENSE" "$package\licenses\Jolt-LICENSE" -Force
Copy-Item "$(Split-Path $Jolt)\NOTICE" "$package\licenses\Jolt-NOTICE" -Force
Copy-Item "$(Split-Path $Jolt)\licenses" "$package\licenses\jolt-dependencies" -Recurse -Force
Copy-Item "$runtime\node_modules\@ui-sdk\core\LICENSE" "$package\licenses\ui-sdk-core-LICENSE" -Force
foreach ($dependency in @('react', 'react-dom', 'scheduler', 'loose-envify', 'js-tokens')) {
  Copy-Item "$runtime\node_modules\$dependency\LICENSE" "$package\licenses\$dependency-LICENSE" -Force
}
Remove-Item "$package\my-agent-runner.exe.build" -Recurse -Force -ErrorAction SilentlyContinue
Copy-Item "$project\README.md" "$package\README.md" -Force
if (Test-Path "$project\.runtime\offline\ripgrep\rg.exe") {
  New-Item -ItemType Directory -Force "$package\bin", "$package\licenses\ripgrep" | Out-Null
  Copy-Item "$project\.runtime\offline\ripgrep\rg.exe" "$package\bin" -Force
  Copy-Item "$project\.runtime\offline\ripgrep\LICENSE-MIT",
            "$project\.runtime\offline\ripgrep\UNLICENSE" "$package\licenses\ripgrep" -Force
}
$zip = "$project\dist\my-agent-runner-windows-x64.zip"
Compress-Archive -Path $package -DestinationPath $zip -Force
if ($UpdateZip) {
  $releaseZip = "$project\dist\runner-$appVersion-windows-x64.zip"
  Copy-Item -LiteralPath $zip -Destination $releaseZip -Force
  Get-FileHash $releaseZip -Algorithm SHA256
}
Write-Host "Package: $package"
Get-FileHash $zip -Algorithm SHA256
