# Build outside both the standalone Runner ZIP and the devctl asset trees.
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$repo = Split-Path (Split-Path $PSScriptRoot)
$missionary = "$repo\projects\my-agent-missionary"
$work = "$PSScriptRoot\.runtime\desktop-build"
$server = "$work\staging"
$public = "$server\public"
$fork = if ($env:SYNAPSE_BAML_FORK_ROOT) { $env:SYNAPSE_BAML_FORK_ROOT } else { "$(Split-Path $repo)\baml" }
if (!(Test-Path "$env:JAVA_HOME\bin\jar.exe")) { throw 'Set JAVA_HOME to the Runner build JDK.' }
if (!(Test-Path "$env:GRAALVM_HOME\bin\native-image.cmd") -or
    !(Select-String -Path "$env:GRAALVM_HOME\release" -Pattern '^JAVA_VERSION="25[.\"]' -Quiet)) {
  throw 'Set GRAALVM_HOME to a Windows x64 GraalVM JDK 25 with Native Image.'
}
if (!(Get-Command cl.exe -ErrorAction Ignore) -or !$env:INCLUDE -or $env:VSCMD_ARG_TGT_ARCH -ne 'x64') {
  throw 'Run from a Visual Studio x64 developer shell with the Windows SDK.'
}
$python = (Get-Command python -ErrorAction Stop).Source
& $python -c 'import websocket, sys; sys.exit(not (__debug__ and sys.version_info >= (3, 11)))'
if ($LASTEXITCODE) { throw 'Use Python 3.11+ without optimization and install native-image/requirements.txt.' }
if (Test-Path $work) { Remove-Item $work -Recurse -Force }
New-Item -ItemType Directory -Force "$work\cp", "$public\js" | Out-Null
& "$missionary\build-baml.ps1" -OutputDirectory "$work\baml"
if (!(Test-Path "$work\baml\classes\native\windows-x86_64\bridge_java.dll")) { throw 'Missing Windows x64 bridge' }
Copy-Item "$fork\LICENSE" "$server\BAML-LICENSE"
Move-Item "$work\baml\classes\native\windows-x86_64\bridge_java.dll" $server

# Keep tools.deps order. Numbered relative paths avoid collisions, user paths
# and Windows command-line length limits. Replace both generated BAML roots.
Push-Location $missionary
try {
  $cp = (clojure -Sdeps '{:paths []}' -Spath -M:baml | Out-String).Trim()
  if ($LASTEXITCODE) { throw 'Desktop classpath resolution failed' }
  $index = 0
  foreach ($entry in $cp.Split(';')) {
    $path = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($entry)
    if ($path -eq "$repo\.runtime\baml-relay\classes") { $path = "$work\baml\classes" }
    if ($path -eq "$repo\.runtime\baml-relay\sdk") { $path = "$work\baml\sdk" }
    $name = 'cp/{0:D4}' -f $index
    if ((Get-Item -LiteralPath $path).PSIsContainer) {
      & "$env:JAVA_HOME\bin\jar.exe" cf "$work\$name.jar" -C $path .
      if ($LASTEXITCODE) { throw "Cannot package $path" }
    } else {
      Copy-Item -LiteralPath $path -Destination "$work\$name.jar"
      Add-Content -Encoding UTF8 "$server\jvm-libraries.txt" "$name.jar $(Split-Path $path -Leaf)"
    }
    $index++
  }
} finally { Pop-Location }

Push-Location $repo
try {
  foreach ($build in 'my-agent-web-rf2','my-agent-articles') {
    $output = "$work\$build".Replace('\','/')
    $merge = '{:output-dir \"' + $output + '\"}'
    clojure -M:dev -m shadow.cljs.devtools.cli --force-spawn --config-merge $merge release $build
    if ($LASTEXITCODE -or !(Test-Path "$output/main.js")) { throw "Release failed: $build" }
  }
  foreach ($root in 'bases/my-agent-web','components/my-agent-classic-ui','components/my-agent-graphite-ui',
      'components/my-agent-minimal-ui','components/re-frame-component','components/re-frame-playbook',
      'components/re-frame-workspace','components/math-rendering') {
    Get-ChildItem "$root/resources/public" -Exclude @('js','articles','articles-assets') | Copy-Item -Destination $public -Recurse -Force
  }
  Copy-Item 'node_modules/mermaid/dist/mermaid.min.js' $public
  Copy-Item "$work\my-agent-web-rf2" "$public\js" -Recurse
} finally { Pop-Location }
Push-Location "$repo\projects\my-agent-articles"
try {
  clojure -M -m com.zihao.my-agent-articles.export $public "$repo\content\my-agent\articles" "$work\my-agent-articles"
  if ($LASTEXITCODE) { throw 'Article export failed' }
} finally { Pop-Location }

& $python -B "$repo\scripts\package-notices.py" --desktop --native-image "$server\licenses" "$public\js\my-agent-web-rf2\main.js" "$public\articles-assets\main.js"
if ($LASTEXITCODE) { throw 'Desktop notices failed' }
& $python -B "$PSScriptRoot\native-image\build.py" $work
if ($LASTEXITCODE) { throw 'Desktop Native Image build or verification failed; see the failed phase above.' }
# Only verified output is visible to Inno Setup.
Rename-Item $server 'server'
