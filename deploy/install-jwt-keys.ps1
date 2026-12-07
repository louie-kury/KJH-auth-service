param(
    [string]$RuntimeFile = '',
    [Parameter(Mandatory = $true)][string]$KeyDir
)

$ErrorActionPreference = 'Stop'

function Read-EnvValue([string]$Path, [string]$Name) {
    foreach ($raw in [System.IO.File]::ReadAllLines($Path)) {
        $line = $raw.TrimEnd("`r")
        if ($line.StartsWith('#')) { continue }
        $eq = $line.IndexOf('=')
        if ($eq -lt 1) { continue }
        if ($line.Substring(0, $eq).Trim() -eq $Name) { return $line.Substring($eq + 1) }
    }
    return ''
}

function Get-Setting([string]$Name) {
    $fromEnv = [Environment]::GetEnvironmentVariable($Name)
    if (-not [string]::IsNullOrWhiteSpace($fromEnv)) { return $fromEnv }
    if (-not [string]::IsNullOrWhiteSpace($RuntimeFile) -and (Test-Path -LiteralPath $RuntimeFile)) {
        return Read-EnvValue $RuntimeFile $Name
    }
    return ''
}

$enabled = (Get-Setting 'AUTH_LOGIN_JWT_ENABLED') -eq 'true'
$activeKid = Get-Setting 'AUTH_LOGIN_JWT_ACTIVE_KID'
$privateKey = [Environment]::GetEnvironmentVariable('JWT_PRIVATE_KEY_PEM')
$publicJwks = [Environment]::GetEnvironmentVariable('JWT_PUBLIC_JWKS')
$hasPrivateKey = -not [string]::IsNullOrWhiteSpace($privateKey)
$hasPublicKeys = -not [string]::IsNullOrWhiteSpace($publicJwks)
if (-not $enabled -and -not $hasPrivateKey -and -not $hasPublicKeys) { return }
if (-not $hasPrivateKey -or -not $hasPublicKeys) {
    throw 'AUTH_DEV_JWT_PRIVATE_KEY_PEM 과 AUTH_DEV_JWT_PUBLIC_JWKS 가 모두 필요합니다.'
}
if ([string]::IsNullOrWhiteSpace($activeKid)) { throw 'AUTH_LOGIN_JWT_ACTIVE_KID 가 비어 있습니다.' }

try {
    if ($privateKey.Trim() -notmatch '\A-----BEGIN PRIVATE KEY-----\s+([A-Za-z0-9+/=\s]+)\s+-----END PRIVATE KEY-----\z') {
        throw 'Invalid PEM'
    }
    $null = [Convert]::FromBase64String($Matches[1])
    $jwks = $publicJwks | ConvertFrom-Json
    if ($jwks.keys -isnot [array] -or $jwks.keys.Count -eq 0) { throw 'Missing public keys' }
    foreach ($key in $jwks.keys) {
        if ($key.kty -ne 'RSA' -or [string]::IsNullOrWhiteSpace($key.kid) -or
            [string]::IsNullOrWhiteSpace($key.n) -or [string]::IsNullOrWhiteSpace($key.e)) {
            throw 'Invalid public RSA key'
        }
        foreach ($field in @('d', 'p', 'q', 'dp', 'dq', 'qi', 'oth', 'k')) {
            if ($key.PSObject.Properties.Name -contains $field) { throw 'Private key in JWKS' }
        }
    }
    if (@($jwks.keys | Where-Object { $_.kid -ceq $activeKid }).Count -ne 1) {
        throw 'Active kid must identify exactly one public key'
    }
} catch {
    throw 'JWT 비밀값은 PKCS#8 PEM 과 공개 RSA JWKS 여야 하고, active kid 와 일치해야 합니다.'
}

$resolved = [System.IO.Path]::GetFullPath($KeyDir)
$files = @{
    'private.pem' = $privateKey.Trim() + [Environment]::NewLine
    'jwks.json' = $publicJwks.Trim() + [Environment]::NewLine
}
New-Item -ItemType Directory -Path $resolved -Force | Out-Null
foreach ($name in $files.Keys) {
    $path = Join-Path $resolved $name
    if (Test-Path -LiteralPath $path) {
        $existing = [System.IO.File]::ReadAllText($path).Replace("`r`n", "`n").Trim()
        $incoming = $files[$name].Replace("`r`n", "`n").Trim()
        if ($existing -cne $incoming) {
            throw '이미 있는 JWT 키 파일이 비밀값과 다릅니다. 키 교체 절차로 바꿉니다.'
        }
    }
}
$identity = [System.Security.Principal.WindowsIdentity]::GetCurrent().Name
icacls $resolved /inheritance:r /grant:r "${identity}:(OI)(CI)F" '*S-1-5-18:(OI)(CI)F' | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'JWT 키 디렉터리 권한 설정에 실패했습니다.' }
$created = @()
try {
    foreach ($name in $files.Keys) {
        $path = Join-Path $resolved $name
        if (-not (Test-Path -LiteralPath $path)) {
            $stream = [System.IO.File]::Open($path, [System.IO.FileMode]::CreateNew, [System.IO.FileAccess]::Write)
            $created += $path
            try {
                $bytes = (New-Object System.Text.UTF8Encoding($false)).GetBytes($files[$name])
                $stream.Write($bytes, 0, $bytes.Length)
            } finally { $stream.Dispose() }
        }
    }
} catch {
    foreach ($path in $created) { Remove-Item -LiteralPath $path -Force -ErrorAction SilentlyContinue }
    throw 'JWT 키 파일을 만들지 못했습니다.'
}
