# Build both Setup and the independently signed ZIP from these same inputs.
. "$PSScriptRoot\desktop-update.ps1"

function New-DesktopPackage($destination, $version, $source, $publicKeyFile, [bool]$isolated) {
  if ($version -notmatch $versionPattern) { throw 'Invalid Desktop version.' }
  $server = "$PSScriptRoot\.runtime\desktop-build\server"
  foreach ($legacy in 'jre','cp','server.args') {
    if (Test-Path "$server\$legacy") { throw "Unexpected JVM payload: $legacy. Rebuild with build-desktop-server.ps1." }
  }
  foreach ($entry in 'my-agent-server.exe','bridge_java.dll','public\js\my-agent-web-rf2\main.js','public\styles\my-agent-stylex.js',
                     'BAML-LICENSE','licenses\rust.txt','licenses\npm.txt','licenses\jvm-embedded.txt','jvm-libraries.txt') {
    if (!(Test-Path "$server\$entry" -PathType Leaf)) { throw "Run build-desktop-server.ps1 first; missing $entry" }
  }
  if (Test-Path -LiteralPath $destination) { throw 'Desktop staging directory must be fresh.' }
  $runner = "$PSScriptRoot\dist\My Agent Runner"
  foreach ($entry in 'my-agent-runner.exe','AppIcon.ico','webview.dll','desktop_shell.dll','resources\runner-ui.js',
                     'licenses\THIRD_PARTY_NOTICES.md','licenses\wire_edn.cljs','licenses\Jolt-NOTICE','licenses\webview-LICENSE') {
    if (!(Test-Path "$runner\$entry" -PathType Leaf)) { throw "Incomplete Runner: $entry" }
  }
  foreach ($entry in 'server','desktop-channel.json','desktop-update.ps1') {
    if (Test-Path "$runner\resources\$entry") { throw 'Unexpected Desktop files in standalone Runner.' }
  }
  $reader = [IO.BinaryReader]::new([IO.File]::OpenRead("$runner\my-agent-runner.exe"))
  try {
    $reader.BaseStream.Position = 60
    $reader.BaseStream.Position = $reader.ReadInt32() + 92
    if ($reader.ReadUInt16() -ne 2) { throw 'Desktop host must use /SUBSYSTEM:WINDOWS.' }
  } finally { $reader.Dispose() }
  [void][IO.Directory]::CreateDirectory($destination)
  # Standalone Runner keeps its own layout. An unchannelled offline Desktop
  # cannot obtain a signed worker later, so keep its bundled worker.
  foreach ($item in Get-ChildItem -LiteralPath $runner -Force) {
    if ($item.Name -eq 'my-agent-kernel.exe' -or ($source -and $item.Name -eq 'intelligence')) { continue }
    Copy-Item -LiteralPath $item.FullName -Destination $destination -Recurse
  }
  $resources = "$destination\resources"
  Copy-Item -LiteralPath $server -Destination $resources -Recurse
  Copy-Item "$PSScriptRoot\desktop-update.ps1" $resources
  [void][IO.Directory]::CreateDirectory("$destination\licenses\webview2")
  Copy-Item "$PSScriptRoot\.runtime\shell-build\_deps\webview2_sdk-src\LICENSE.txt" "$destination\licenses\webview2"
  if (!$source -and !$publicKeyFile) { return }
  if (!$source -or !$publicKeyFile) { throw 'Supply both DesktopSource and DesktopPublicKey.' }
  $key = Open-Key (Get-Content -Raw -LiteralPath $publicKeyFile)
  $channel = @{enabled=$true; version=$version; source=$source; publicKey=$key.ToXmlString($false); isolated=$isolated}
  [IO.File]::WriteAllText("$resources\desktop-channel.json", ($channel | ConvertTo-Json -Compress), $utf8)
  Read-Channel $resources
}
