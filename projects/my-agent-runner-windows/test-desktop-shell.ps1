# Native capability suite for the Windows desktop shell, mirroring
# projects/my-agent-runner-macos/test-native.sh. It reuses the package build
# directory so the WebView2 SDK is fetched at most once, and it never touches the
# real notification platform: the shell's test override records delivery instead
# of showing a Toast.
param([switch]$Rebuild)

$ErrorActionPreference = 'Stop'
$project = $PSScriptRoot
$build = Join-Path $project '.runtime\shell-build'
$testData = Join-Path $build 'test-app-data'

# A machine-wide toolchain file (for example a Rust MSVC setup) breaks MSBuild here.
$toolchain = $env:CMAKE_TOOLCHAIN_FILE
$env:CMAKE_TOOLCHAIN_FILE = $null
try {
    $cache = Join-Path $build 'CMakeCache.txt'
    if ($Rebuild -or -not (Test-Path $cache) -or (Select-String -Path $cache -Pattern '^DESKTOP_WEBVIEW_BUILD_DLL:BOOL=ON$' -Quiet)) {
        cmake -S (Join-Path $project 'native') -B $build -G 'Visual Studio 17 2022' -A x64 -DDESKTOP_WEBVIEW_BUILD_DLL=OFF
        if ($LASTEXITCODE -ne 0) { throw 'CMake configure failed' }
    }
    cmake --build $build --config Release --target desktop_shell_test --parallel
    if ($LASTEXITCODE -ne 0) { throw 'Native desktop shell test build failed' }
} finally {
    $env:CMAKE_TOOLCHAIN_FILE = $toolchain
}

$previousTestData = $env:MY_AGENT_RUNNER_TEST_APP_DATA
try {
    Remove-Item $testData -Recurse -Force -ErrorAction SilentlyContinue
    $env:MY_AGENT_RUNNER_TEST_APP_DATA = $testData
    & (Join-Path $build 'Release\desktop_shell_test.exe')
    $result = $LASTEXITCODE
    $testLog = Join-Path $testData 'Logs\runner.log'
    if (Test-Path $testLog) { Get-Content $testLog }
} finally {
    $env:MY_AGENT_RUNNER_TEST_APP_DATA = $previousTestData
    Remove-Item $testData -Recurse -Force -ErrorAction SilentlyContinue
}
exit $result
