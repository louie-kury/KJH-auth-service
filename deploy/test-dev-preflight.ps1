$ErrorActionPreference = 'Stop'
$workflow = Get-Content -LiteralPath (Join-Path $PSScriptRoot '../.github/workflows/deploy-dev.yml') -Raw
$match = [regex]::Match($workflow, '(?ms)^        run: \|\r?\n(?<body>.*)\z')
if (-not $match.Success) { throw 'Development deployment script not found.' }
$body = [regex]::Replace($match.Groups['body'].Value, '(?m)^          ', '')
$run = [scriptblock]::Create($body)
$names = @('AUTH_LOGOUT_BOUNDARY_VERIFIED', 'AUTH_LOGIN_JWT_ENABLED', 'AUTH_SESSION_INTERNAL_KEY', 'AUTH_SESSION_PREVIOUS_INTERNAL_KEY',
    'KAFKA_BOOTSTRAP_SERVERS', 'MYSQL_URL', 'MYSQL_USERNAME', 'MYSQL_PASSWORD', 'MYSQL_PWD', 'DOCKER_NETWORK')
$saved = @{}
foreach ($name in $names) { $saved[$name] = [Environment]::GetEnvironmentVariable($name) }
function docker {
    $script:dockerCalls += ($args -join ' ')
    $global:LASTEXITCODE = 0
    if ($script:scenario -eq 'compose_failure' -and $args -contains 'config') { $global:LASTEXITCODE = 9 }
    if ($args[0] -eq 'run') {
        switch ($script:scenario) {
            'schema_missing' { '0' }
            'check_failure' { $global:LASTEXITCODE = 1 }
            default { '1' }
        }
    }
}
Push-Location (Join-Path $PSScriptRoot '..')
try {
    foreach ($script:scenario in @('success', 'missing_key', 'short_key', 'long_key', 'whitespace_key',
            'nonascii_key', 'invalid_previous', 'rotation', 'disabled', 'invalid_flag', 'compose_failure', 'key32', 'key256',
            'schema_missing', 'check_failure', 'invalid_mysql_url', 'missing_kafka', 'blank_kafka',
            'boundary_missing', 'boundary_false', 'boundary_case', 'boundary_whitespace', 'boundary_disabled')) {
        $env:AUTH_LOGOUT_BOUNDARY_VERIFIED = 'true'
        $env:AUTH_LOGIN_JWT_ENABLED = ''
        $env:AUTH_SESSION_INTERNAL_KEY = 'synthetic-current-session-key-0000000000'
        $env:AUTH_SESSION_PREVIOUS_INTERNAL_KEY = ''
        $env:KAFKA_BOOTSTRAP_SERVERS = 'fixture-broker:9092,fixture-backup:9093'
        $env:MYSQL_URL = 'jdbc:mysql://fixture-db:3306/svc_identity?sslMode=DISABLED'
        $env:MYSQL_USERNAME = 'fixture'
        $env:MYSQL_PASSWORD = 'synthetic-mysql-password-000000'
        $env:MYSQL_PWD = ''
        $env:DOCKER_NETWORK = 'fixture-net'
        switch ($script:scenario) {
            'boundary_missing' { $env:AUTH_LOGOUT_BOUNDARY_VERIFIED = '' }
            'boundary_false' { $env:AUTH_LOGOUT_BOUNDARY_VERIFIED = 'false' }
            'boundary_case' { $env:AUTH_LOGOUT_BOUNDARY_VERIFIED = 'TRUE' }
            'boundary_whitespace' { $env:AUTH_LOGOUT_BOUNDARY_VERIFIED = ' true ' }
            'boundary_disabled' { $env:AUTH_LOGOUT_BOUNDARY_VERIFIED = ''; $env:AUTH_LOGIN_JWT_ENABLED = 'false' }
            'missing_kafka' { $env:KAFKA_BOOTSTRAP_SERVERS = '' }
            'blank_kafka' { $env:KAFKA_BOOTSTRAP_SERVERS = ' ' }
            'invalid_mysql_url' { $env:MYSQL_URL = 'jdbc:postgresql://fixture-db/svc_identity' }
            'key32' { $env:AUTH_SESSION_INTERNAL_KEY = 'x' * 32 }
            'key256' { $env:AUTH_SESSION_INTERNAL_KEY = 'x' * 256 }
            'missing_key' { $env:AUTH_SESSION_INTERNAL_KEY = '' }
            'short_key' { $env:AUTH_SESSION_INTERNAL_KEY = 'synthetic-short' }
            'long_key' { $env:AUTH_SESSION_INTERNAL_KEY = 'x' * 257 }
            'whitespace_key' { $env:AUTH_SESSION_INTERNAL_KEY = 'synthetic-current-session-key with-space' }
            'nonascii_key' { $env:AUTH_SESSION_INTERNAL_KEY = ('x' * 32) + [char]0xE9 }
            'invalid_previous' { $env:AUTH_SESSION_PREVIOUS_INTERNAL_KEY = 'synthetic-short-previous' }
            'rotation' { $env:AUTH_SESSION_PREVIOUS_INTERNAL_KEY = 'synthetic-previous-session-key-000000000' }
            'disabled' { $env:AUTH_LOGIN_JWT_ENABLED = 'false'; $env:AUTH_SESSION_INTERNAL_KEY = '' }
            'invalid_flag' { $env:AUTH_LOGIN_JWT_ENABLED = 'invalid' }
        }
        $script:dockerCalls = @()
        $failed = $false
        $output = ''
        try { $output = (& $run 2>&1 | Out-String) } catch { $failed = $true; $output = $_.Exception.Message }
        $allowed = $script:scenario -in @('success', 'rotation', 'disabled', 'key32', 'key256')
        if ($failed -eq $allowed) { throw "Unexpected deployment result: $script:scenario" }
        $upCalls = @($script:dockerCalls | Where-Object { $_ -match ' up ' })
        if ($upCalls.Count -ne [int]$allowed) { throw "Unexpected replacement attempt: $script:scenario" }
        $expectedCalls = switch ($script:scenario) {
            { $_ -in @('compose_failure', 'invalid_mysql_url') } { 1 }
            { $_ -in @('schema_missing', 'check_failure') } { 2 }
            default { if ($allowed) { 3 } else { 0 } }
        }
        if ($script:dockerCalls.Count -ne $expectedCalls) { throw "Unexpected Docker calls: $script:scenario" }
        if ($allowed -and $script:dockerCalls[0] -notmatch ' config --quiet$') { throw 'Compose validation must run first.' }
        $runCalls = @($script:dockerCalls | Where-Object { $_ -match '^run ' })
        if ($runCalls.Count -and $runCalls[0] -notlike 'run --rm --network fixture-net -e MYSQL_PWD mysql:8.4.13 mysql -h fixture-db -P 3306 -u fixture -N -B -e SELECT (SELECT COUNT(*) FROM information_schema.columns *withdrawal_cleanup_pending*uk_profile_nickname*svc_identity') {
            throw "Unexpected schema check: $script:scenario"
        }
        foreach ($name in @('AUTH_SESSION_INTERNAL_KEY', 'AUTH_SESSION_PREVIOUS_INTERNAL_KEY', 'MYSQL_PASSWORD')) {
            $value = [Environment]::GetEnvironmentVariable($name)
            if ($value -and ($output.Contains($value) -or ($script:dockerCalls -join "`n").Contains($value))) {
                throw "Secret value leaked: $script:scenario"
            }
        }
        Write-Output "PASS: $script:scenario"
    }
} finally {
    Pop-Location
    foreach ($name in $names) { [Environment]::SetEnvironmentVariable($name, $saved[$name]) }
}
