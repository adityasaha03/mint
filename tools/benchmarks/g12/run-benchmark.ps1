param(
    [switch]$Smoke,
    [int]$Size = 1000,
    [ValidateSet("MIXED", "SINGLE_ACCOUNT")]
    [string]$Profile = "MIXED",
    [long]$Seed = 20261231,
    [int]$Warmups = 1,
    [int]$Reps = 3,
    [string]$Heap = "1536m",
    [string]$OutDir = "$env:TEMP\mint-g12-results"
)

$ErrorActionPreference = "Stop"
$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..\..\..")).Path
Push-Location $repoRoot
try {
    & .\gradlew.bat --no-daemon :bridge:hostClasspath
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    $cp = (Get-Content -Raw "bridge\build\host.cp").Trim()
    $commit = (git rev-parse --short HEAD).Trim()
    New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

    $tag = if ($Smoke) { "smoke" } else { "$($Profile.ToLower())-$Size" }
    $jsonPath = Join-Path $OutDir "mint-bench-$tag.json"
    $csvPath = Join-Path $OutDir "mint-bench-$tag.csv"

    $jvmArgs = @("-Xmx$Heap", "-cp", $cp, "dev.mint.bridge.benchmarks.MintBenchmarkKt",
        "--profile", $Profile, "--seed", "$Seed", "--commit", $commit,
        "--json", $jsonPath, "--csv", $csvPath)
    if ($Smoke) {
        $jvmArgs += "--smoke"
    } else {
        $jvmArgs += @("--size", "$Size", "--warmups", "$Warmups", "--reps", "$Reps")
    }

    Write-Host "Running MintBenchmarkKt ($tag) with -Xmx$Heap -> $OutDir"
    & java @jvmArgs
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
