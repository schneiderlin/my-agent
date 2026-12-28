param(
  [Parameter(Mandatory)][string]$DesktopSource,
  [Parameter(Mandatory)][string]$DesktopPublicKey,
  [Parameter(Mandatory)][string]$SigningKey,
  [Parameter(Mandatory)][string]$OutputDirectory,
  [switch]$IsolatedTest,
  [string]$EmbeddingDirectory,
  [string]$Withdraw,
  [switch]$Renew
)
. "$PSScriptRoot\desktop-package.ps1"
$output = [IO.Directory]::CreateDirectory($ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($OutputDirectory)).FullName
$manifest = "$output\manifest.json"
$key = Open-Key (Get-Content -Raw -LiteralPath $SigningKey) -Signing
$public = Open-Key (Get-Content -Raw -LiteralPath $DesktopPublicKey)
if ($key.ToXmlString($false) -cne $public.ToXmlString($false)) { throw 'Signing key mismatch.' }
$config = @{source=$DesktopSource}
function Publish-Zip($directory, $name, [long]$limit = 1GB) {
  $zip = "$output\$name"
  [IO.Compression.ZipFile]::CreateFromDirectory($directory, $zip)
  $stream = [IO.File]::OpenRead($zip)
  try {
    $size = $stream.Length
    if ($size -gt $limit) { throw 'Desktop ZIP exceeds the downloader limit.' }
    $digest = [Security.Cryptography.SHA256]::Create().ComputeHash($stream)
  } finally { $stream.Dispose() }
  @{url=[uri]::new([uri]$DesktopSource,$name).AbsoluteUri; size=$size;
    sha256=[BitConverter]::ToString($digest).Replace('-','').ToLowerInvariant();
    signature=[Convert]::ToBase64String($key.SignHash($digest, 'SHA256'))}
}
$body = @{channel='stable'; product='my-agent-desktop'; source=$DesktopSource; releases=@(); expires=0}
if ([IO.File]::Exists($manifest)) {
  $body = Read-SignedManifest $config $public ([IO.File]::ReadAllText($manifest)) -AllowExpired
}
if ($Withdraw -or $Renew) {
  if (!$body.releases.Count) { throw 'No signed history.' }
  if ($Withdraw) {
    $entry = $body.releases | Where-Object version -eq $Withdraw
    if (!$entry) { throw 'Unknown version.' }
    $entry.yanked = $true
  }
} else {
  $version = (Get-Content -Raw "$PSScriptRoot\.runtime\runner-app-version.txt").Trim()
  if ($body.releases | Where-Object version -eq $version) { throw 'Desktop versions are immutable.' }
  $stage = "$PSScriptRoot\.runtime\zip-$([guid]::NewGuid().ToString('N'))"
  Add-Type -AssemblyName System.IO.Compression.FileSystem
  try {
    $null = New-DesktopPackage $stage $version $DesktopSource $DesktopPublicKey $IsolatedTest
    $release = Publish-Zip $stage "desktop-$version-windows-x64.zip"
    $release += @{version=$version;platform='windows';arch='x64';yanked=$false;units=@{}}
    foreach ($unit in $units.Keys) { $release.units[$unit] = Get-UnitHash $stage $unit }
    $prior = $body.releases | Where-Object { !$_.yanked -and [version]$_.version -lt [version]$version } |
      Sort-Object { [version]$_.version } -Descending | Select-Object -First 1
    if ($prior -and $prior.PSObject.Properties['units']) {
      $reuse = @($units.Keys | Where-Object { $prior.units.$_ -ceq $release.units.$_ })
      if ($reuse.Count) {
        foreach ($unit in $reuse) { Remove-Item -LiteralPath (Join-Path $stage $units[$unit]) -Force -Recurse }
        $delta = Publish-Zip $stage "desktop-$version-from-$($prior.version)-windows-x64.zip"
        if ($delta.size -lt $release.size) { $release.delta = $delta + @{from=$prior.version;reuse=$reuse} }
      }
    }
    $worker = "$PSScriptRoot\dist\My Agent Runner\intelligence"
    if (Test-Path $worker) {
      $hash = Get-TreeHash $worker
      if ($prior -and $prior.PSObject.Properties['intelligence'] -and $prior.intelligence.content -eq $hash) {
        $release.intelligence = $prior.intelligence
      } else {
        $release.intelligence = (Publish-Zip $worker "intelligence-$version-windows-x64.zip") + @{content=$hash;version=$version;protocol=1}
      }
    }
    if ($EmbeddingDirectory) {
      $files = @{}
      $entries = @(Get-ChildItem -LiteralPath $EmbeddingDirectory -Force)
      if ($entries.Count -ne 3) { throw 'Unexpected embedding package layout.' }
      foreach ($file in $entries) {
        if ($file.PSIsContainer -or ($file.Attributes -band [IO.FileAttributes]::ReparsePoint) -or
            $file.Name -cnotin 'embedding-worker.exe','model.onnx','tokenizer.json') { throw 'Unexpected embedding file.' }
        $files[$file.Name] = (Get-FileHash -LiteralPath $file.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
      }
      $release.embedding = (Publish-Zip $EmbeddingDirectory "embedding-$version-windows-x64.zip" 2GB) + @{files=$files;version=$version;protocol=1}
    }
    $body.releases += @($release)
  } finally { if (Test-Path $stage) { Remove-Item -LiteralPath $stage -Recurse -Force } }
}
$body.expires = [DateTimeOffset]::UtcNow.AddDays(14).ToUnixTimeSeconds()
$bytes = $utf8.GetBytes(($body | ConvertTo-Json -Compress -Depth 6))
$text = @{body=[Convert]::ToBase64String($bytes); signature=[Convert]::ToBase64String($key.SignData($bytes,'SHA256'))} | ConvertTo-Json -Compress
if ($text.Length -gt 1MB) { throw 'Manifest exceeds the channel limit.' }
$null = Read-SignedManifest $config $public $text
$temp = "$manifest.$([guid]::NewGuid()).tmp"
[IO.File]::WriteAllText($temp, $text, $utf8)
if ([IO.File]::Exists($manifest)) { [IO.File]::Replace($temp,$manifest,"$temp.previous"); [IO.File]::Delete("$temp.previous") }
else { [IO.File]::Move($temp,$manifest) }
Write-Host "Signed local manifest: $manifest"
