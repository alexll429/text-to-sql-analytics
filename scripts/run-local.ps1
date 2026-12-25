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

$jdk17 = "C:\Program Files\Java\jdk-17"
if (Test-Path -LiteralPath (Join-Path $jdk17 "bin\java.exe")) {
    # The machine-wide JAVA_HOME points to Java 8; this project requires Java 17.
    $env:JAVA_HOME = $jdk17
}
elseif (-not $env:JAVA_HOME -or -not (Test-Path -LiteralPath (Join-Path $env:JAVA_HOME "bin\java.exe"))) {
    throw "JDK 17 not found. Install JDK 17 or set JAVA_HOME to a JDK 17 installation."
}

& .\mvnw.cmd spring-boot:run
