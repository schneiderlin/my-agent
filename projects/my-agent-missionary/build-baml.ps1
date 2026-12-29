param([string]$OutputDirectory)
# Build the local BAML Java SDK used by the Missionary backend, once per
# machine/arch. Output lands in the repo-root .runtime/ directory, which is
# gitignored and host specific.
$ErrorActionPreference = 'Stop'

$project = $PSScriptRoot
$repo = Split-Path (Split-Path $project -Parent) -Parent
$bamlRoot = if ($env:SYNAPSE_BAML_FORK_ROOT) {
    $env:SYNAPSE_BAML_FORK_ROOT
} else {
    Join-Path (Split-Path $repo -Parent) 'baml'
}
$build = if ($OutputDirectory) {
    if (Test-Path $OutputDirectory) { throw 'Use a fresh BAML output directory.' }
    [IO.Path]::GetFullPath($OutputDirectory)
} else { Join-Path $repo '.runtime/baml-relay' }
$nativeArch = switch ($env:PROCESSOR_ARCHITECTURE) {
    'AMD64' { 'x86_64' }
    'ARM64' { 'aarch64' }
    default { throw "Unsupported host architecture: $env:PROCESSOR_ARCHITECTURE" }
}
$nativeDir = Join-Path $build "classes/native/windows-$nativeArch"

Push-Location $repo
try {
    # Generate the SDK and native bridge from the same toolchain revision.
    $flags = $env:RUSTFLAGS
    try {
        $env:RUSTFLAGS = "$flags --remap-path-prefix=$env:USERPROFILE=/build --remap-path-prefix=$bamlRoot=/baml"
        cargo build --locked --release -p baml_cli -p bridge_java --manifest-path "$bamlRoot/baml_language/Cargo.toml"
        if ($LASTEXITCODE -ne 0) { throw 'BAML native build failed' }
    } finally { $env:RUSTFLAGS = $flags }

    foreach ($directory in @('classes', 'sdk', 'project/baml_src')) {
        $path = Join-Path $build $directory
        if (Test-Path $path) { Remove-Item -Recurse -Force $path }
    }
    New-Item -ItemType Directory -Force "$build/project", $nativeDir | Out-Null
    Copy-Item "$project/baml-java.toml" "$build/project/baml.toml"
    Copy-Item -Recurse "$repo/components/baml-relay/baml_src" "$build/project/baml_src"
    & "$bamlRoot/baml_language/target/release/baml-cli.exe" generate --project-dir "$build/project" --agent-skill-check off
    if ($LASTEXITCODE -ne 0) { throw 'BAML Java SDK generation failed' }

    Push-Location $project
    try {
        # The project's :baml alias supplies jspecify without shell-sensitive
        # -Sdeps EDN.
        $classpath = (clojure -Spath -M:baml | Out-String).Trim()
        if ($LASTEXITCODE -ne 0) { throw 'BAML Java classpath resolution failed' }
    } finally {
        Pop-Location
    }

    $sources = Get-ChildItem "$bamlRoot/baml_language/sdks/java/baml_bridge/src/main/java", "$build/sdk" -Recurse -Filter '*.java' |
        ForEach-Object { '"' + $_.FullName.Replace('\', '/') + '"' }
    $sourcesFile = Join-Path $build 'sources.txt'
    [IO.File]::WriteAllLines($sourcesFile, [string[]]$sources, [Text.UTF8Encoding]::new($false))
    javac --release 17 -cp $classpath -d "$build/classes" "@$sourcesFile"
    if ($LASTEXITCODE -ne 0) { throw 'BAML Java compilation failed' }
    Copy-Item "$bamlRoot/baml_language/target/release/bridge_java.dll" $nativeDir
    Write-Output "BAML Java SDK ready in $build"
} finally {
    Pop-Location
}
