param([Parameter(Mandatory=$true)][string]$Binary)
$ErrorActionPreference = 'Stop'
$Binary = (Resolve-Path $Binary).Path
$root = Join-Path ([IO.Path]::GetTempPath()) ('runner native-' + [guid]::NewGuid())
$owner = $null
$childId = $null
$writers = @()
New-Item -ItemType Directory $root | Out-Null

function Wait-Until([scriptblock]$Condition) {
    $deadline = [DateTime]::UtcNow.AddSeconds(10)
    while (-not (& $Condition)) {
        if ([DateTime]::UtcNow -gt $deadline) { throw 'Native Windows test timed out' }
        Start-Sleep -Milliseconds 20
    }
}

function Expect-Failure([string[]]$Arguments) {
    $failed = Start-Process $Binary -ArgumentList $Arguments -PassThru -NoNewWindow `
        -RedirectStandardOutput (Join-Path $root 'expected.out') -RedirectStandardError (Join-Path $root 'expected.err')
    # Windows PowerShell 5 otherwise loses the exit code after the PID exits.
    $null = $failed.Handle
    if (-not $failed.WaitForExit(10000)) { Stop-Process -Id $failed.Id -Force; throw 'Expected failure hung' }
    if ($failed.ExitCode -ne 1) { throw "Expected exit 1, got $($failed.ExitCode)" }
}

try {
    & $Binary
    if ($LASTEXITCODE -ne 0) { throw 'Native capability suite failed' }
    foreach ($scenario in @('orderly', 'forced')) {
        $dir = Join-Path $root $scenario
        New-Item -ItemType Directory $dir | Out-Null
        $owner = Start-Process $Binary -ArgumentList @('hold', ('"' + $dir + '"')) -PassThru -NoNewWindow `
            -RedirectStandardOutput (Join-Path $dir 'out.log') -RedirectStandardError (Join-Path $dir 'err.log')
        Wait-Until { (Test-Path (Join-Path $dir 'ready')) -and (Test-Path (Join-Path $dir 'child.pid')) }
        $childId = [int](Get-Content (Join-Path $dir 'child.pid'))
        if (-not (Get-Process -Id $childId -ErrorAction SilentlyContinue)) { throw 'Tool did not start' }
        Expect-Failure -Arguments @('lock', ('"' + $dir + '"'))
        if (Test-Path (Join-Path $dir 'second')) { throw 'Second owner opened storage before locking' }
        Expect-Failure -Arguments @('cli', ('"' + $dir + '"'), 'run', '--server', 'http://127.0.0.1:9',
            '--data-dir', ('"' + (Join-Path $dir 'login') + '"'))
        if (Test-Path (Join-Path $dir 'login')) { throw 'Second CLI mutated login data' }
        if ($scenario -eq 'orderly') {
            Set-Content (Join-Path $dir 'release') 'stop'
        } else {
            Stop-Process -Id $owner.Id -Force
        }
        if (-not $owner.WaitForExit(10000)) { throw 'Owner failed to exit' }
        Wait-Until { -not (Get-Process -Id $childId -ErrorAction SilentlyContinue) }
        $childId = $null
        $owner = $null
        & $Binary lock $dir
        if ($LASTEXITCODE -ne 0) { throw 'User lock was not released on exit' }
        Write-Host "$scenario exit: child terminated and singleton lock reacquired"
    }
    Expect-Failure -Arguments @('fatal', ('"' + $root + '"'))
    if (Test-Path (Join-Path $root 'hook-ran')) { throw 'Fatal exit ran orderly hooks' }

    # Independent native CLI writers must serialize read/replace without lost updates.
    $config = Join-Path $root 'config'
    foreach ($name in @('a', 'b', 'c', 'd')) {
        $directory = Join-Path $root $name
        New-Item -ItemType Directory $directory | Out-Null
        $writer = Start-Process $Binary -ArgumentList @('cli', ('"' + $root + '"'), 'directories', 'add',
            ('"' + $directory + '"'), '--data-dir', ('"' + $config + '"')) -PassThru -NoNewWindow
        $null = $writer.Handle
        $writers += $writer
    }
    foreach ($writer in $writers) {
        if (-not $writer.WaitForExit(10000)) { throw 'Directory writer timed out' }
        if ($writer.ExitCode -ne 0) { throw 'Directory writer failed' }
    }
    $choices = & $Binary cli $root directories list --data-dir $config
    foreach ($name in @('a', 'b', 'c', 'd')) {
        # EDN doubles backslashes in Windows paths.
        if (-not $choices.Contains((Join-Path $root $name).Replace('\', '\\'))) { throw 'Lost directory update' }
    }
    Write-Host 'PASS: native Windows lifecycle, fatal storage, singleton and concurrent directory mutations'
} finally {
    if ($owner -and -not $owner.HasExited) { Stop-Process -Id $owner.Id -Force }
    if ($childId) { Stop-Process -Id $childId -Force -ErrorAction SilentlyContinue }
    foreach ($writer in $writers) { if (-not $writer.HasExited) { Stop-Process -Id $writer.Id -Force } }
    Remove-Item $root -Recurse -Force
}
