param(
    [string]$PostgresBin = 'C:/Program Files/PostgreSQL/18/bin'
)

$ErrorActionPreference = 'Stop'
$projectRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$testData = Join-Path $projectRoot ('target/postgres-test-' + [guid]::NewGuid().ToString('N'))
$logPath = "$testData.log"
$previousUrl = $env:LEARNON_POSTGRES_TEST_URL
$previousPassword = $env:LEARNON_POSTGRES_TEST_PASSWORD
$started = $false

function Invoke-Checked {
    param([string]$Program, [string[]]$Arguments)
    if ([System.IO.Path]::GetFileName($Program) -eq 'pg_ctl.exe') {
        # Await only pg_ctl, not the long-lived server's inherited output handles.
        # PowerShell redirection can otherwise hang after "server started".
        $quotedArguments = $Arguments | ForEach-Object { '"' + $_.Replace('"', '\"') + '"' }
        $controlProcess = Start-Process -FilePath $Program -ArgumentList $quotedArguments -PassThru -WindowStyle Hidden
        if (-not $controlProcess.WaitForExit(60000)) { throw 'Postgres control command timed out.' }
        if ($controlProcess.ExitCode -ne 0) { throw "$Program exited with code $($controlProcess.ExitCode)" }
        return
    }
    & $Program @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Program exited with code $LASTEXITCODE" }
}

foreach ($program in @('initdb.exe', 'pg_ctl.exe', 'psql.exe')) {
    if (-not (Test-Path -LiteralPath (Join-Path $PostgresBin $program))) {
        throw "Missing $program. Set -PostgresBin to your PostgreSQL bin directory."
    }
}

# Use a separate loopback-only cluster; never run these tests on hosted data.
$listener = [System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Loopback, 0)
$listener.Start()
$port = $listener.LocalEndpoint.Port
$listener.Stop()

Push-Location $projectRoot
try {
    Invoke-Checked (Join-Path $PostgresBin 'initdb.exe') @(
        '-D', $testData, '-U', 'postgres', '--auth-local=trust', '--auth-host=trust',
        '-E', 'UTF8', '--no-locale'
    )
    Invoke-Checked (Join-Path $PostgresBin 'pg_ctl.exe') @(
        '-D', $testData, '-l', $logPath, '-o', "-p $port -h 127.0.0.1", '-w', 'start'
    )
    $started = $true
    $psql = Join-Path $PostgresBin 'psql.exe'
    $connection = @('-h', '127.0.0.1', '-p', "$port", '-U', 'postgres', '-v', 'ON_ERROR_STOP=1')
    Invoke-Checked $psql ($connection + @(
        '-d', 'postgres', '-c', 'create database learnon_test',
        '-c', 'create role anon nologin', '-c', 'create role authenticated nologin'
    ))
    Get-ChildItem -LiteralPath 'supabase/migrations' -Filter '*.sql' | Sort-Object Name | ForEach-Object {
        Invoke-Checked $psql ($connection + @('-d', 'learnon_test', '-f', $_.FullName))
    }
    Invoke-Checked $psql ($connection + @('-d', 'learnon_test', '-f', 'supabase/rollback/create_learnon_schema.sql'))
    Get-ChildItem -LiteralPath 'supabase/migrations' -Filter '*.sql' | Sort-Object Name | ForEach-Object {
        Invoke-Checked $psql ($connection + @('-d', 'learnon_test', '-f', $_.FullName))
    }
    $env:LEARNON_POSTGRES_TEST_URL = "jdbc:postgresql://127.0.0.1:$port/learnon_test"
    $env:LEARNON_POSTGRES_TEST_PASSWORD = 'local-test-only'
    Invoke-Checked 'mvn' @('test')
} finally {
    $env:LEARNON_POSTGRES_TEST_URL = $previousUrl
    $env:LEARNON_POSTGRES_TEST_PASSWORD = $previousPassword
    try {
        if ($started) {
            Invoke-Checked (Join-Path $PostgresBin 'pg_ctl.exe') @('-D', $testData, '-m', 'fast', '-w', 'stop')
        }
    } finally {
        Pop-Location
    }
}
# Retain the stopped cluster and logs under ignored target/ for diagnosis.
