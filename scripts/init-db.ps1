param(
    [string]$MysqlHost = "127.0.0.1",
    [int]$Port = 3306,
    [string]$RootUser = "root"
)

$ErrorActionPreference = "Stop"
$projectRoot = Split-Path -Parent $PSScriptRoot
Set-Location -LiteralPath $projectRoot

$mysqlCommand = Get-Command mysql -ErrorAction SilentlyContinue
$mysql = if ($mysqlCommand) { $mysqlCommand.Source } else { "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe" }
if (-not (Test-Path -LiteralPath $mysql)) {
    throw "mysql.exe not found. Add MySQL bin to PATH or edit this script."
}

$rootPtr = $null
if ($env:TEXT2SQL_ROOT_PASSWORD) {
    # Optional non-interactive path for automation; do not persist this variable in project files.
    $rootPassword = $env:TEXT2SQL_ROOT_PASSWORD
}
else {
    $rootSecure = Read-Host "MySQL root password ($RootUser@$MysqlHost`:$Port)" -AsSecureString
    $rootPtr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($rootSecure)
    $rootPassword = [Runtime.InteropServices.Marshal]::PtrToStringAuto($rootPtr)
}
try {
    # Only the admin step uses the root account. The application itself will use analyst_ro.
    $env:MYSQL_PWD = $rootPassword
    & $mysql --default-character-set=utf8mb4 --protocol=TCP -h $MysqlHost -P $Port -u $RootUser -e "source db/init.sql"
    if ($LASTEXITCODE -ne 0) { throw "Failed to execute db/init.sql" }
    & $mysql --default-character-set=utf8mb4 --protocol=TCP -h $MysqlHost -P $Port -u $RootUser -e "source db/seed.sql"
    if ($LASTEXITCODE -ne 0) { throw "Failed to execute db/seed.sql" }

    # Generate a random, URL-safe password for the read-only application account.
    $alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
    $readonlyPassword = -join (1..24 | ForEach-Object { $alphabet[(Get-Random -Maximum $alphabet.Length)] })
    $userSql = "CREATE USER IF NOT EXISTS 'analyst_ro'@'localhost' IDENTIFIED BY '$readonlyPassword'; ALTER USER 'analyst_ro'@'localhost' IDENTIFIED BY '$readonlyPassword'; GRANT SELECT ON analytics_demo.* TO 'analyst_ro'@'localhost';"
    & $mysql --default-character-set=utf8mb4 --protocol=TCP -h $MysqlHost -P $Port -u $RootUser -e $userSql
    if ($LASTEXITCODE -ne 0) { throw "Failed to create the analyst_ro read-only account" }

    # Verify that the read-only account can count rows.
    $env:MYSQL_PWD = $readonlyPassword
    $count = & $mysql --default-character-set=utf8mb4 --protocol=TCP -h $MysqlHost -P $Port -u analyst_ro -N -B -e "SELECT COUNT(*) FROM analytics_demo.orders;"
    if ($LASTEXITCODE -ne 0) { throw "Read-only account verification failed" }

    $url = "jdbc:mysql://${MysqlHost}:${Port}/analytics_demo?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&useSSL=false"
    $envLines = @(
        "DB_URL=$url",
        "DB_USERNAME=analyst_ro",
        "DB_PASSWORD=$readonlyPassword"
    )
    $utf8 = New-Object System.Text.UTF8Encoding($false)
    [System.IO.File]::WriteAllLines((Join-Path $projectRoot ".env.local"), $envLines, $utf8)

    Write-Output ""
    Write-Output "Database ready. Orders count: $count"
    Write-Output "Read-only account: analyst_ro (password saved only in .env.local, which is git-ignored)."
    Write-Output "Next: .\scripts\run-local.ps1"
}
finally {
    Remove-Item Env:MYSQL_PWD -ErrorAction SilentlyContinue
    if ($rootPtr) { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($rootPtr) }
}
