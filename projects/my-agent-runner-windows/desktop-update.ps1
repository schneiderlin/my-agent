param(
  [Parameter(Position=0)][int]$RunnerPid,
  [Parameter(Position=1)][string]$InstallDirectory,
  [Parameter(Position=2)][string]$Payload,
  [string]$Handoff,
  [switch]$Check, [switch]$Recover,
  [ValidateSet('install','remove')][string]$Intelligence,
  [string]$DataDirectory
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$utf8 = [Text.UTF8Encoding]::new($false, $true)
$versionPattern = '\A(?:0|[1-9][0-9]{0,3})(?:\.(?:0|[1-9][0-9]{0,3})){2}\z'

function Read-Channel($directory) {
  $config = [IO.File]::ReadAllText("$directory\desktop-channel.json", $utf8) | ConvertFrom-Json
  $uri = [uri]$config.source
  if ($config.enabled -isnot [bool] -or !$config.enabled -or $config.version -notmatch $versionPattern -or
      $config.isolated -isnot [bool] -or $uri.UserInfo -or $uri.Query -or $uri.Fragment -or
      $uri.AbsoluteUri -cne $config.source -or $config.source -cnotmatch '\A[!-~]+/manifest\.json\z' -or
      !($uri.Scheme -eq 'https' -or ($config.isolated -and $uri.Scheme -eq 'http' -and $uri.Host -eq '127.0.0.1'))) {
    throw 'Invalid Desktop channel.'
  }
  $config
}

function Open-Key([string]$xml, [switch]$Signing) {
  $key = [Security.Cryptography.RSACryptoServiceProvider]::new([Security.Cryptography.CspParameters]@{ProviderType=24;Flags='CreateEphemeralKey'})
  $key.FromXmlString($xml)
  if ($key.KeySize -lt 3072 -or $key.PublicOnly -eq $Signing.IsPresent) { throw 'Expected RSA 3072+ public or signing key.' }
  $key
}

function Read-SignedManifest($config, $key, [string]$text, [switch]$AllowExpired) {
  $envelope = ConvertFrom-Json -InputObject $text
  $bytes = [Convert]::FromBase64String($envelope.body)
  if (!$key.VerifyData($bytes, 'SHA256', [Convert]::FromBase64String($envelope.signature))) { throw 'Invalid Desktop signature.' }
  $body = $utf8.GetString($bytes) | ConvertFrom-Json
  $now = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
  if ($body.product -cne 'my-agent-desktop' -or $body.channel -cne 'stable' -or $body.source -cne $config.source -or
      $body.releases -isnot [array] -or (!$AllowExpired -and ($body.expires -le $now -or $body.expires -gt $now + 31*86400))) {
    throw 'Wrong or expired Desktop manifest.'
  }
  $seen = @{}
  foreach ($item in $body.releases) {
    $version = $item.version
    $url = [uri]::new([uri]$config.source, "desktop-$version-windows-x64.zip").AbsoluteUri
    if ($version -notmatch $versionPattern -or $seen.ContainsKey($version) -or $item.platform -cne 'windows' -or
        $item.arch -cne 'x64' -or $item.yanked -isnot [bool] -or $item.url -cne $url -or
        $item.size -isnot [long] -and $item.size -isnot [int] -or $item.size -le 0 -or $item.size -gt 1GB -or
        $item.sha256 -cnotmatch '\A[0-9a-f]{64}\z') { throw 'Invalid Desktop release.' }
    $seen[$version] = $true
  }
  $body
}

function Get-Manifest($config, $key) {
  Add-Type -AssemblyName System.Net.Http
  $handler = [Net.Http.HttpClientHandler]::new()
  $handler.AllowAutoRedirect = $false
  $handler.UseCookies = $false
  $client = [Net.Http.HttpClient]::new($handler)
  try {
    $client.Timeout = [TimeSpan]::FromSeconds(10)
    $client.MaxResponseContentBufferSize = 1MB
    $client.DefaultRequestHeaders.Add('Cache-Control','no-cache, no-store')
    $response = $client.GetAsync([uri]$config.source).GetAwaiter().GetResult()
    if ([int]$response.StatusCode -ne 200) { throw 'Desktop manifest unavailable.' }
    Read-SignedManifest $config $key ($utf8.GetString($response.Content.ReadAsByteArrayAsync().Result))
  } finally { $client.Dispose() }
}

$units = [ordered]@{host='my-agent-runner.exe';server='resources\server\my-agent-server.exe';web='resources\server\public';baml='resources\server\bridge_java.dll'}

function Get-UnitHash($directory, $unit) {
  if (!$units.Contains($unit)) { throw 'Unknown Desktop unit.' }
  $path = Join-Path $directory $units[$unit]
  if (![IO.Directory]::Exists($path)) { return (Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash }
  Get-TreeHash $path
}

function Get-TreeHash($path) {
  [string[]]$lines = @(foreach ($file in Get-ChildItem -LiteralPath $path -Recurse -File -Force) {
    $file.FullName.Substring($path.Length) + ':' + (Get-FileHash -LiteralPath $file.FullName).Hash
  })
  [array]::Sort($lines, [StringComparer]::Ordinal)
  $sha = [Security.Cryptography.SHA256]::Create()
  try { [BitConverter]::ToString($sha.ComputeHash($utf8.GetBytes(($lines -join "`n")))).Replace('-','') }
  finally { $sha.Dispose() }
}

function Get-Offer($release, $installed, $directory) {
  if (!$release.yanked -and $release.PSObject.Properties['delta'] -and $release.delta.from -eq $installed) {
    $delta = $release.delta
    $expected = [uri]::new([uri]$release.url,"desktop-$($release.version)-from-$installed-windows-x64.zip").AbsoluteUri
    if ($delta.url -cne $expected -or $delta.size -le 0 -or $delta.size -ge $release.size) { throw 'Invalid delta.' }
    foreach ($unit in $delta.reuse) {
      try { if ((Get-UnitHash $directory $unit) -cne $release.units.$unit) { return $release } }
      catch { return $release }
    }
    return $delta
  }
  $release
}

function Assert-Space($path, [long]$required) {
  $drive = [IO.DriveInfo]::new([IO.Path]::GetPathRoot($path))
  if ($drive.AvailableFreeSpace -lt $required + 64MB) { throw 'Insufficient space for Desktop update.' }
}

if ($MyInvocation.InvocationName -eq '.') { return }
if ($Check) {
  $config = Read-Channel $PSScriptRoot
  $key = Open-Key $config.publicKey
  $body = Get-Manifest $config $key
  $releases = @(foreach ($release in $body.releases) {
    $offer = Get-Offer $release $config.version (Split-Path $PSScriptRoot)
    @{version=$release.version;platform=$release.platform;arch=$release.arch;yanked=$release.yanked;
      url=$offer.url;size=$offer.size;sha256=$offer.sha256}
  })
  $json = @{origin=([uri]$config.source).GetLeftPart('Authority'); manifest=@{channel='stable'; releases=$releases}} | ConvertTo-Json -Depth 5 -Compress
  if ($json -cmatch '[^ -~]') { throw 'Non-ASCII Desktop manifest.' }
  [Console]::WriteLine($json)
  exit 0
}

function Assert-Plain($path) {
  if (([IO.File]::GetAttributes($path) -band [IO.FileAttributes]::ReparsePoint) -ne 0) { throw "Unexpected link: $path" }
}

function Assert-Tree($directory) {
  Assert-Plain $directory
  foreach ($path in [IO.Directory]::EnumerateFileSystemEntries($directory)) {
    Assert-Plain $path
    if ([IO.Directory]::Exists($path)) { Assert-Tree $path }
  }
}

function Remove-Tree($directory) {
  if ([IO.Directory]::Exists($directory)) {
    Assert-Tree $directory
    Remove-Item -LiteralPath $directory -Force -Recurse
  }
}

function Get-WorkerRelease($config, $key) {
  $release = (Get-Manifest $config $key).releases | Where-Object version -eq $config.version
  if (!$release -or $release.yanked -or !$release.PSObject.Properties['intelligence']) { throw 'Component unavailable.' }
  $item = $release.intelligence
  if ($item.protocol -ne 1 -or $item.version -notmatch $versionPattern -or $item.size -le 0 -or $item.size -gt 256MB -or
      $item.url -cne [uri]::new([uri]$config.source,"intelligence-$($item.version)-windows-x64.zip").AbsoluteUri) {
    throw 'Invalid intelligence component.'
  }
  $item
}

function Install-Worker($root) {
  $config = Read-Channel $PSScriptRoot
  $key = Open-Key $config.publicKey
  $item = Get-WorkerRelease $config $key
  $dest = "$root\intelligence"
  if ((Test-Path $dest) -and (Get-TreeHash $dest) -ceq $item.content) { return }
  Assert-Space $root ($item.size + 512MB)
  $stage = "$root\stage-$([guid]::NewGuid())"
  [void][IO.Directory]::CreateDirectory($stage)
  $handler = [Net.Http.HttpClientHandler]::new()
  $handler.AllowAutoRedirect = $false
  $handler.UseCookies = $false
  $client = [Net.Http.HttpClient]::new($handler)
  try {
    $client.Timeout = [TimeSpan]::FromMinutes(5)
    $client.MaxResponseContentBufferSize = $item.size
    $bytes = $client.GetByteArrayAsync([uri]$item.url).GetAwaiter().GetResult()
    $digest = [Security.Cryptography.SHA256]::Create().ComputeHash($bytes)
    if ($bytes.Length -ne $item.size -or [BitConverter]::ToString($digest).Replace('-','') -ne $item.sha256 -or
        !$key.VerifyHash($digest,'SHA256',[Convert]::FromBase64String($item.signature))) { throw 'Invalid worker signature.' }
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    [IO.File]::WriteAllBytes("$stage\payload.zip",$bytes)
    [IO.Compression.ZipFile]::ExtractToDirectory("$stage\payload.zip","$stage\next")
    foreach ($name in 'runtime\bin\java.exe','worker.jar','clj-kondo.exe') {
      if (![IO.File]::Exists("$stage\next\$name")) { throw 'Incomplete intelligence worker.' }
    }
    if ((Get-TreeHash "$stage\next") -cne $item.content -or (Get-WorkerRelease $config $key).sha256 -ne $item.sha256) {
      throw 'Changed or withdrawn component.'
    }
    if (Test-Path $dest) { [IO.Directory]::Move($dest,"$root\previous") }
    try { [IO.Directory]::Move("$stage\next",$dest) }
    catch { if (Test-Path "$root\previous") { [IO.Directory]::Move("$root\previous",$dest) }; throw }
    Remove-Tree "$root\previous"
  } finally { $client.Dispose(); Remove-Tree $stage }
}

if ($Intelligence) {
  if (![IO.Path]::IsPathRooted($DataDirectory)) { throw 'Missing Desktop profile.' }
  $root = Join-Path $DataDirectory 'components\code-v1'
  [void][IO.Directory]::CreateDirectory($root)
  Assert-Plain (Split-Path $root)
  Assert-Tree $root
  $guard = [IO.File]::Open("$root\install.lock",'OpenOrCreate','ReadWrite','None')
  try {
    if ((Test-Path "$root\previous") -and !(Test-Path "$root\intelligence")) {
      [IO.Directory]::Move("$root\previous","$root\intelligence")
    }
    Remove-Tree "$root\previous"
    if ($Intelligence -eq 'remove') { Remove-Tree "$root\intelligence" } else { Install-Worker $root }
  } finally { $guard.Dispose() }
  exit 0
}

function Set-Phase($phase) {
  $record = @{phase=$phase; from=$config.version; to=$version; id=$id} | ConvertTo-Json -Compress
  $temp = "$state\$id.tmp"
  $file = [IO.File]::Open($temp,'Create','Write','None')
  try {
    $bytes = $utf8.GetBytes($record)
    $file.Write($bytes,0,$bytes.Length)
    $file.Flush($true)
  } finally { $file.Dispose() }
  if ([IO.File]::Exists($pending)) {
    [IO.File]::Replace($temp,$pending,"$temp.old")
    [IO.File]::Delete("$temp.old")
  } else { [IO.File]::Move($temp,$pending) }
}

# On Windows the native probe can exit just before its image is unlocked.
# Keep the transaction pending during a bounded retry, including on rollback.
function Move-Desktop($source, $destination) {
  for ($attempt = 0; ; $attempt++) {
    try { [IO.Directory]::Move($source,$destination); return }
    catch [IO.IOException], [UnauthorizedAccessException] {
      if ($attempt -ge 20 -or [IO.Directory]::Exists($destination)) { throw }
      Start-Sleep -Milliseconds 250
    }
  }
}

function Assert-LocalStore {
  if (!(Test-Path -LiteralPath $local -ErrorAction Stop)) { return }
  Assert-Plain "$data\local"
  Assert-Plain $local
  if (![IO.Directory]::Exists($local)) { throw 'Invalid local store directory.' }
}

function Restore-Desktop {
  if (![IO.File]::Exists($pending)) { return }
  Assert-LocalStore
  $record = [IO.File]::ReadAllText($pending) | ConvertFrom-Json
  if ($record.id -cnotmatch '\A[0-9a-f]{32}\z' -or $record.to -ne $version) { throw 'Invalid Desktop transaction.' }
  $old = "$state\previous-$($record.id)"
  if ([IO.Directory]::Exists($old)) {
    Assert-Plain $old
    if ((Read-Channel "$old\resources").version -ne $record.from) { throw 'Wrong rollback version.' }
    if ([IO.Directory]::Exists($install)) {
      if ((Read-Channel "$install\resources").version -ne $record.to) { throw 'Installation changed outside Desktop.' }
      Move-Desktop $install "$state\failed-$($record.id)"
    }
    Move-Desktop $old $install
  }
  if ((Read-Channel "$install\resources").version -ne $record.from) { throw 'Cannot confirm previous installation.' }
  [IO.File]::Delete($pending)
  Remove-Tree "$state\candidate-$($record.id)"
  Remove-Tree "$state\failed-$($record.id)"
  Remove-Tree "$cache\probe-$($record.id)"
}

function Confirm-Release($digest, $size) {
  $release = (Get-Manifest $config $key).releases | Where-Object version -eq $version
  if (!$release -or $release.yanked) { throw 'Withdrawn Desktop release.' }
  $entry = if ($size -eq $release.size) { $release } else { Get-Offer $release $config.version $install }
  if ($entry.size -ne $size -or
      $entry.sha256 -ne [BitConverter]::ToString($digest).Replace('-','') -or
      !$key.VerifyHash($digest,'SHA256',[Convert]::FromBase64String($entry.signature))) {
    throw 'Withdrawn, unsigned or changed Desktop ZIP.'
  }
  $release
}

function Test-Candidate {
  $next = Read-Channel "$candidate\resources"
  if ($next.source -cne $config.source -or $next.publicKey -cne $config.publicKey -or
      $next.isolated -ne $config.isolated -or $next.version -ne $version) { throw 'Candidate channel mismatch.' }
  foreach ($file in 'my-agent-runner.exe','resources\desktop-update.ps1','resources\server\my-agent-server.exe',
                     'resources\server\bridge_java.dll','resources\server\public\js\my-agent-web-rf2\main.js','resources\runner-ui.js') {
    if (![IO.File]::Exists("$candidate\$file")) { throw "Incomplete Desktop: $file" }
  }
  Set-Phase 'snapshot'
  [void][IO.Directory]::CreateDirectory("$trial\local")
  if ([IO.Directory]::Exists($local)) {
    Assert-Tree $local
    $total = (Get-ChildItem -LiteralPath $local -File -Recurse -Force | Measure-Object -Property Length -Sum).Sum
    Assert-Space $trial $total
    # Never copy the lock itself. Keep the original exclusively locked through commit.
    [void][IO.Directory]::CreateDirectory("$trial\local\server")
    foreach ($path in [IO.Directory]::EnumerateFileSystemEntries($local)) {
      if ($path -ne "$local\desktop.lock") { Copy-Item -LiteralPath $path -Destination "$trial\local\server" -Recurse -Force }
    }
    if (Test-Path -LiteralPath "$local.cutover" -ErrorAction Stop) {
      Assert-Plain "$local.cutover"
      if (Test-Path -LiteralPath "$local.cutover\pending.edn" -ErrorAction Stop) { throw 'Unfinished data conversion.' }
      [void][IO.Directory]::CreateDirectory("$trial\local\server.cutover")
      foreach ($name in 'released.edn','committed.edn') {
        Assert-Plain "$local.cutover\$name"
        [IO.File]::Copy("$local.cutover\$name", "$trial\local\server.cutover\$name")
      }
    }
  }
  [IO.File]::Create("$trial\desktop-update-probe.marker").Dispose()
  Set-Phase 'probe'
  $start = [Diagnostics.ProcessStartInfo]::new("$candidate\my-agent-runner.exe")
  $start.UseShellExecute = $false
  $start.WorkingDirectory = $candidate
  $start.Arguments = "--data-dir `"$trial`" --desktop-update-probe"
  $start.EnvironmentVariables['MY_AGENT_RUNNER_TEST_APP_DATA'] = $trial
  $start.EnvironmentVariables['MY_AGENT_RUNNER_ASSETS'] = "$candidate\resources"
  # The detached helper has no console handles. Jolt's probe writes startup
  # diagnostics before the Desktop shell normally redirects these streams.
  $start.RedirectStandardOutput = $true
  $start.RedirectStandardError = $true
  $process = [Diagnostics.Process]::Start($start)
  $stdout = $process.StandardOutput.BaseStream.CopyToAsync([IO.Stream]::Null)
  $stderr = $process.StandardError.BaseStream.CopyToAsync([IO.Stream]::Null)
  try {
    if (!$process.WaitForExit(630000)) { $process.Kill(); throw 'Desktop probe timeout.' }
    if ($process.ExitCode -ne 0) { throw "Desktop probe failed: $($process.ExitCode)" }
  } finally { $process.Dispose() }
}

function Read-InstalledChannel {
  Assert-Plain $install
  $installed = Read-Channel "$install\resources"
  if ([version]$version -le [version]$installed.version -or
      (Get-FileHash -LiteralPath "$install\resources\desktop-channel.json").Hash -ne (Get-FileHash -LiteralPath "$PSScriptRoot\desktop-channel.json").Hash -or
      (Get-FileHash -LiteralPath "$install\resources\desktop-update.ps1").Hash -ne (Get-FileHash -LiteralPath $PSCommandPath).Hash) { throw 'Stale Desktop helper or version.' }
  $installed
}

function Wait-RunnerExit {
  # The host is still alive and waiting for us. Pin its handle before Ready;
  # never look up the PID or the executable path again after signalling it.
  $runner = Get-Process -Id $RunnerPid -ErrorAction SilentlyContinue
  if (!$runner) { throw 'Runner exited before handoff.' }
  $ready = $commit = $null
  try {
    if (!$runner.Handle) { throw 'Cannot open Runner process handle.' }
    if ($runner.Path -ne "$install\my-agent-runner.exe") { throw 'Runner identity mismatch.' }
    $name = "Local\MyAgent-$Handoff"
    $ready = [Threading.EventWaitHandle]::OpenExisting("$name-ready")
    $commit = [Threading.EventWaitHandle]::new($false,'ManualReset',"$name-commit")
    if (!$ready.Set() -or !$commit.WaitOne(10000)) { throw 'Handoff not committed.' }
    if (!$runner.WaitForExit(180000)) { throw 'Runner exit timed out after 180 seconds.' }
  } finally {
    if ($ready) { $ready.Dispose() }
    if ($commit) { $commit.Dispose() }
    $runner.Dispose()
  }
}

function Start-Desktop {
  $info = [Diagnostics.ProcessStartInfo]::new("$install\my-agent-runner.exe")
  $info.UseShellExecute = $false
  $info.WorkingDirectory = $install
  $info.Arguments = "--data-dir `"$data`""
  $info.EnvironmentVariables['MY_AGENT_UPDATE_START'] = $id
  $started = [Threading.EventWaitHandle]::new($false,'ManualReset',"Local\MyAgent-$id-started")
  $child = $null
  try {
    $child = [Diagnostics.Process]::Start($info)
    $timer = [Diagnostics.Stopwatch]::StartNew()
    while (!$started.WaitOne(250)) {
      if ($child.HasExited) { throw "Desktop exited before startup: $($child.ExitCode)" }
      if ($timer.Elapsed.TotalSeconds -ge 120) { throw 'Desktop startup timed out.' }
    }
  } finally {
    if ($child) { $child.Dispose() }
    $started.Dispose()
  }
}

$install = [IO.Path]::GetFullPath($InstallDirectory).TrimEnd('\')
$state = "$install.desktop-update"
$pending = "$state\pending.json"
$version = Split-Path $PSScriptRoot -Leaf
$cache = Split-Path $PSScriptRoot -Parent
$data = Split-Path $cache -Parent
$local = "$data\local\server"
if ($version -notmatch $versionPattern -or (Split-Path $cache -Leaf) -ne 'desktop-updates' -or
    (!$Recover -and ($RunnerPid -le 0 -or $Payload -ne "$PSScriptRoot\payload.zip" -or
      $Handoff -cnotmatch '\A[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}\z'))) { throw 'Invalid Desktop helper invocation.' }
$id = [guid]::NewGuid().ToString('N')
$candidate = "$state\candidate-$id"
$trial = "$cache\probe-$id"
$previous = "$state\previous-$id"
$restart = $false
$lock = $null
$own = $false
Assert-Plain $cache
Assert-Plain $PSScriptRoot
[void][IO.Directory]::CreateDirectory($state)
Assert-Plain $state
$guard = $null
try {
  $guard = [IO.File]::Open("$state\helper.lock",'OpenOrCreate','ReadWrite','None')
  if (!$Recover) {
    if ([IO.File]::Exists($pending)) { throw 'Recover interrupted Desktop installation first.' }
    Assert-Plain $Payload
    Assert-LocalStore
    $config = Read-InstalledChannel
    $key = Open-Key $config.publicKey
    Wait-RunnerExit
    # A separate installer might have changed the installation during shutdown.
    $null = Read-InstalledChannel
    $restart = $true
  }
  Assert-LocalStore
  if ([IO.Directory]::Exists($local)) {
    if ([IO.File]::Exists("$local\desktop.lock")) { Assert-Plain "$local\desktop.lock" }
    $lock = [IO.File]::Open("$local\desktop.lock",'OpenOrCreate','ReadWrite','None')
  }
  if ($Recover) { Restore-Desktop; return }
  Set-Phase 'prepare'
  $own = $true
  Assert-Plain $Payload
  $stream = [IO.File]::OpenRead($Payload)
  try {
    $size = $stream.Length
    if ($size -gt 1GB) { throw 'Oversized Desktop payload.' }
    $digest = [Security.Cryptography.SHA256]::Create().ComputeHash($stream)
    $release = Confirm-Release $digest $size
    Add-Type -AssemblyName System.IO.Compression
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $stream.Position = 0
    $archive = [IO.Compression.ZipArchive]::new($stream,'Read')
    try {
      Assert-Space $candidate ($archive.Entries | Measure-Object -Property Length -Sum).Sum
      [IO.Compression.ZipFileExtensions]::ExtractToDirectory($archive,$candidate)
    } finally { $archive.Dispose() }
  } finally { $stream.Dispose() }
  if ($release.size -ne $size) {
    Assert-Tree $install
    foreach ($unit in $release.delta.reuse) {
      $relative = $units[$unit]
      $target = Join-Path $candidate $relative
      if (Test-Path -LiteralPath $target) { throw 'Overlapping delta.' }
      Copy-Item -LiteralPath (Join-Path $install $relative) -Destination $target -Recurse -Force
      if ((Get-UnitHash $candidate $unit) -cne $release.units.$unit) { throw 'Corrupt reused component.' }
    }
  }
  Assert-LocalStore
  Test-Candidate
  $null = Confirm-Release $digest $size
  Assert-LocalStore
  Set-Phase 'switch'
  Move-Desktop $install $previous
  Move-Desktop $candidate $install
  # This rename opens the startup gate. Never restore an old snapshot past it.
  [IO.File]::Move($pending,"$state\accepted-$id.json")
  $own = $false
  Remove-Item -LiteralPath $Payload,"$PSScriptRoot\meta.edn" -Force -ErrorAction SilentlyContinue
  foreach ($accepted in [IO.Directory]::EnumerateFiles($state,'accepted-*.json')) {
    if ([IO.Path]::GetFileName($accepted) -match '^accepted-([a-f0-9]{32})\.json$' -and $Matches[1] -ne $id) {
      Remove-Tree "$state\previous-$($Matches[1])"
      [IO.File]::Delete($accepted)
    }
  }
} catch {
  Add-Content -LiteralPath "$PSScriptRoot\install.log" -Value "$(Get-Date -Format o) [$id] $($_.Exception.Message)" -ErrorAction SilentlyContinue
  if ($own) { Restore-Desktop }
  throw
} finally {
  if ($lock) { $lock.Dispose() }
  try {
    if ($restart -and ![IO.File]::Exists($pending)) { Assert-LocalStore; Start-Desktop }
  } catch {
    Add-Content -LiteralPath "$PSScriptRoot\install.log" -Value "$(Get-Date -Format o) [$id] restart: $($_.Exception.Message)" -ErrorAction SilentlyContinue
    throw
  } finally {
    if ($guard) { $guard.Dispose() }
    Remove-Tree $trial
    Remove-Tree $candidate
  }
}
