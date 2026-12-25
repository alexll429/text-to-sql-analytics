$ErrorActionPreference = "Stop"
$projectRoot = Split-Path -Parent $PSScriptRoot
Set-Location -LiteralPath $projectRoot

if (-not (Test-Path -LiteralPath (Join-Path $projectRoot ".env.local"))) {
    throw "Missing .env.local. Run .\scripts\init-db.ps1 and configure DEEPSEEK_API_KEY first."
}

# Reuse the env loading and JDK 17 selection from run-local.ps1, but run the
# non-web eval profile so EvalRunner executes once and the process exits.
$env:SPRING_PROFILES_ACTIVE = "eval"
& (Join-Path $PSScriptRoot "run-local.ps1")
