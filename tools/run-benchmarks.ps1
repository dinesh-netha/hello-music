param(
    [int]$Trials = 3,
    [switch]$SkipAndroid,
    [switch]$SkipWeb,
    [switch]$SkipGo
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot

function Get-Percentile([double[]]$sorted, [double]$p) {
    if ($sorted.Length -eq 0) { return 0.0 }
    if ($sorted.Length -eq 1) { return $sorted[0] }
    $idx = [math]::Ceiling($p * $sorted.Length) - 1
    $idx = [math]::Max(0, [math]::Min($sorted.Length - 1, $idx))
    return $sorted[$idx]
}

function Measure-Trials([string]$name, [int]$count, [scriptblock]$action) {
    $samples = @()
    for ($i = 1; $i -le $count; $i++) {
        $sw = [System.Diagnostics.Stopwatch]::StartNew()
        & $action
        $sw.Stop()
        $samples += [math]::Round($sw.Elapsed.TotalSeconds, 3)
    }
    $sorted = $samples | Sort-Object
    $median = Get-Percentile $sorted 0.50
    $p95 = Get-Percentile $sorted 0.95
    return [ordered]@{
        status = "PASS"
        trials = $count
        samplesSeconds = $samples
        medianSeconds = $median
        p95Seconds = $p95
        minSeconds = $sorted[0]
        maxSeconds = $sorted[$sorted.Length - 1]
    }
}

$commit = (git -C $root rev-parse --short HEAD 2>$null)
$suites = [ordered]@{}

if (-not $SkipWeb) {
    Push-Location (Join-Path $root "web\app")
    try {
        $suites["webTypecheck"] = Measure-Trials "webTypecheck" $Trials {
            npm run typecheck | Out-Null
            if ($LASTEXITCODE -ne 0) { throw "Web typecheck failed" }
        }
        $suites["webVitest"] = Measure-Trials "webVitest" $Trials {
            npm test -- --run | Out-Null
            if ($LASTEXITCODE -ne 0) { throw "Web Vitest failed" }
        }
        $suites["webProdBuild"] = Measure-Trials "webProdBuild" $Trials {
            npm run build | Out-Null
            if ($LASTEXITCODE -ne 0) { throw "Web Vite build failed" }
        }
    } finally { Pop-Location }
}

if (-not $SkipGo) {
    Push-Location (Join-Path $root "backend")
    try {
        $suites["goBackend"] = Measure-Trials "goBackend" $Trials {
            go test -count=1 ./... | Out-Null
            if ($LASTEXITCODE -ne 0) { throw "Go backend tests failed" }
        }
    } finally { Pop-Location }
}

if (-not $SkipAndroid) {
    Push-Location $root
    try {
        $suites["androidUnit"] = Measure-Trials "androidUnit" $Trials {
            & .\gradlew.bat :app:testProdDebugUnitTest | Out-Null
            if ($LASTEXITCODE -ne 0) { throw "Android unit tests failed" }
        }
    } finally { Pop-Location }
}

$report = [ordered]@{
    project = "Hello Music"
    commit = $commit
    timestampUtc = (Get-Date).ToUniversalTime().ToString("yyyy-MM-ddTHH:mm:ssZ")
    os = [System.Environment]::OSVersion.VersionString
    suites = $suites
}

$report | ConvertTo-Json -Depth 5
