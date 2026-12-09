param(
  [string]$DataDir = "",
  [string]$UploadDir = "",
  [string]$BackupRoot = ""
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
if (-not $DataDir) { $DataDir = Join-Path $root "data" }
if (-not $UploadDir) { $UploadDir = Join-Path $root "uploads" }
if (-not $BackupRoot) { $BackupRoot = Join-Path $root "backups" }

$stamp = Get-Date -Format "yyyyMMdd-HHmmss"
$target = Join-Path $BackupRoot $stamp
New-Item -ItemType Directory -Force -Path $target | Out-Null

$db = Join-Path $DataDir "db.json"
$bak = Join-Path $DataDir "db.json.bak"
if (Test-Path $db) { Copy-Item $db (Join-Path $target "db.json") }
if (Test-Path $bak) { Copy-Item $bak (Join-Path $target "db.json.bak") }

if (Test-Path $UploadDir) {
  $uploadTarget = Join-Path $target "uploads"
  New-Item -ItemType Directory -Force -Path $uploadTarget | Out-Null
  Get-ChildItem $UploadDir -Force | Copy-Item -Destination $uploadTarget -Recurse -Force
}

Write-Host "Backup complete: $target"
