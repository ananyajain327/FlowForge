# Starts the FlowForge backend with the persistent local profile.
# The database lives outside the repository under %LOCALAPPDATA%\FlowForge.

$ErrorActionPreference = "Stop"

$repoRoot = Split-Path -Parent $PSScriptRoot
$backendDir = Join-Path $repoRoot "backend"
$localAppData = $env:LOCALAPPDATA
if ([string]::IsNullOrWhiteSpace($localAppData)) {
    $localAppData = [Environment]::GetFolderPath("LocalApplicationData")
}

function Get-OrCreateSecret {
    param([Parameter(Mandatory = $true)][string]$Path)

    if (-not (Test-Path -LiteralPath $Path)) {
        $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
        try {
            $bytes = New-Object byte[] 48
            $rng.GetBytes($bytes)
            [Convert]::ToBase64String($bytes) | Set-Content -LiteralPath $Path -NoNewline
        }
        finally {
            $rng.Dispose()
        }
    }

    return (Get-Content -LiteralPath $Path -Raw).Trim()
}

$listener = Get-NetTCPConnection -State Listen -LocalPort 8080 -ErrorAction SilentlyContinue
if ($listener) {
    throw "Port 8080 is already in use. Stop the existing backend before starting the local profile."
}

$dataDir = $env:FLOWFORGE_LOCAL_DATA_DIR
if ([string]::IsNullOrWhiteSpace($dataDir)) {
    $dataDir = Join-Path $localAppData "FlowForge\data"
}
New-Item -ItemType Directory -Force -Path $dataDir | Out-Null
$env:FLOWFORGE_LOCAL_DATA_DIR = ($dataDir -replace '\\', '/')

$secretDir = Join-Path $localAppData "FlowForge\secrets"
New-Item -ItemType Directory -Force -Path $secretDir | Out-Null

if ([string]::IsNullOrWhiteSpace($env:JWT_SECRET)) {
    $env:JWT_SECRET = Get-OrCreateSecret -Path (Join-Path $secretDir "jwt-secret.txt")
}
if ([string]::IsNullOrWhiteSpace($env:BOOTSTRAP_SECRET)) {
    $env:BOOTSTRAP_SECRET = Get-OrCreateSecret -Path (Join-Path $secretDir "bootstrap-secret.txt")
}

$env:SPRING_PROFILES_ACTIVE = "local"

Write-Host "Starting FlowForge backend with profile 'local'."
Write-Host "Persistent H2 database: $($env:FLOWFORGE_LOCAL_DATA_DIR)/flowforge_local.mv.db"
Write-Host "Listening on http://127.0.0.1:8080 (loopback only)."
Write-Host "Press Ctrl+C to stop."

Push-Location $backendDir
try {
    & ".\mvnw.cmd" spring-boot:run "-Dspring-boot.run.profiles=local"
    exit $LASTEXITCODE
}
finally {
    Pop-Location
}
