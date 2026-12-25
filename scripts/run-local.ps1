$ErrorActionPreference = "Stop"
$projectRoot = Split-Path -Parent $PSScriptRoot
Set-Location -LiteralPath $projectRoot

$envFile = Join-Path $projectRoot ".env.local"
if (-not (Test-Path -LiteralPath $envFile)) {
    throw "Missing .env.local. Run .\scripts\init-db.ps1 first."
}

foreach ($line in Get-Content -LiteralPath $envFile -Encoding UTF8) {
    if ($line -match "^\s*#" -or $line -notmatch "=") { continue }
    $name, $value = $line.Split("=", 2)
    [Environment]::SetEnvironmentVariable($name.Trim(), $value, "Process")
}

if (-not $env:JAVA_HOME) {
    $candidate = "C:\Program Files\Java\jdk-17"
    if (Test-Path -LiteralPath $candidate) { $env:JAVA_HOME = $candidate }
}

& .\mvnw.cmd spring-boot:run
