$ErrorActionPreference = 'Stop'
$workflow = Get-Content -LiteralPath (Join-Path $PSScriptRoot '../.github/workflows/deploy-dev.yml') -Raw
$match = [regex]::Match($workflow, '(?ms)^        run: \|\r?\n(?<body>.*)\z')
if (-not $match.Success) { throw 'Development deployment script not found.' }
$body = [regex]::Replace($match.Groups['body'].Value, '(?m)^          ', '')
$run = [scriptblock]::Create($body)
$names = @('AUTH_LOGIN_JWT_ENABLED', 'AUTH_SESSION_INTERNAL_KEY', 'AUTH_SESSION_PREVIOUS_INTERNAL_KEY')
$saved = @{}
foreach ($name in $names) { $saved[$name] = [Environment]::GetEnvironmentVariable($name) }
function docker {
    $script:dockerCalls += ($args -join ' ')
    $global:LASTEXITCODE = 0
    if ($script:scenario -eq 'compose_failure' -and $args -contains 'config') { $global:LASTEXITCODE = 9 }
}
try {
    foreach ($script:scenario in @('success', 'missing_key', 'short_key', 'long_key', 'whitespace_key',
            'nonascii_key', 'invalid_previous', 'rotation', 'disabled', 'invalid_flag', 'compose_failure', 'key32', 'key256')) {
        $env:AUTH_LOGIN_JWT_ENABLED = ''
        $env:AUTH_SESSION_INTERNAL_KEY = 'synthetic-current-session-key-0000000000'
        $env:AUTH_SESSION_PREVIOUS_INTERNAL_KEY = ''
        switch ($script:scenario) {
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
        $expectedCalls = if ($allowed) { 2 } elseif ($script:scenario -eq 'compose_failure') { 1 } else { 0 }
        if ($script:dockerCalls.Count -ne $expectedCalls) { throw "Unexpected Docker calls: $script:scenario" }
        if ($allowed -and $script:dockerCalls[0] -notmatch ' config --quiet$') { throw 'Compose validation must run first.' }
        foreach ($name in @('AUTH_SESSION_INTERNAL_KEY', 'AUTH_SESSION_PREVIOUS_INTERNAL_KEY')) {
            $value = [Environment]::GetEnvironmentVariable($name)
            if ($value -and $output.Contains($value)) { throw "Secret value leaked: $script:scenario" }
        }
        Write-Output "PASS: $script:scenario"
    }
} finally {
    foreach ($name in $names) { [Environment]::SetEnvironmentVariable($name, $saved[$name]) }
}
