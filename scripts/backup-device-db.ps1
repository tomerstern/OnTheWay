<#
.SYNOPSIS
  Backs up the on-device OnTheWay Room database before any install, per the Part A data-safety rule:
  never install a build without a confirmed backup of what's currently on the phone first.

.DESCRIPTION
  Pulls databases/ontheway.db (+ -wal/-shm if present) via `adb run-as` into
  C:\Dev\OnTheWay\backups\<timestamp>\, since the app is debuggable but not rooted so a plain
  `adb pull` of /data/data/... is refused. Confirms every pulled file is non-empty before reporting
  success - run this, confirm its output, before installing anything on the physical device.

  Deliberately does NOT set `$ErrorActionPreference = "Stop"`: adb routinely writes its own
  progress/status text (e.g. "1 file pulled...") to stderr even on a clean success, and PowerShell
  5.1 wraps any native-command stderr line as a non-terminating error - with ErrorActionPreference
  set to Stop, that gets promoted into a terminating exception and aborts the script after the
  *first* file, even though the pull actually succeeded. `$?` is corrupted the same way, so it's
  never checked either. The real, reliable signal for a native command's success is `$LASTEXITCODE`,
  checked explicitly after every `adb` call below via Invoke-AdbChecked.
#>

$env:Path += ";C:\Users\tomer\AppData\Local\Android\Sdk\platform-tools"

function Invoke-AdbChecked {
    param([Parameter(Mandatory = $true)][string[]]$ArgList)
    & adb @ArgList
    if ($LASTEXITCODE -ne 0) {
        throw "adb $($ArgList -join ' ') failed with exit code $LASTEXITCODE"
    }
}

try {
    $packageName = "com.tomer.ontheway"
    $timestamp = Get-Date -Format "yyyyMMdd-HHmmss"
    $backupDir = "C:\Dev\OnTheWay\backups\$timestamp"
    New-Item -ItemType Directory -Force -Path $backupDir | Out-Null

    $remoteDir = "/data/data/$packageName/databases"
    $files = @("ontheway.db", "ontheway.db-wal", "ontheway.db-shm")
    $pulledAny = $false

    $remoteListing = & adb shell run-as $packageName ls $remoteDir
    if ($LASTEXITCODE -ne 0) {
        throw "adb shell run-as ls failed with exit code $LASTEXITCODE - is the device connected and the app installed/debuggable?"
    }

    foreach ($file in $files) {
        $tmpRemote = "/sdcard/Download/_backup_$file"
        if ($remoteListing -notcontains $file) {
            Write-Host "Skip (not present on device): $file"
            continue
        }

        Invoke-AdbChecked -ArgList @("shell", "run-as", $packageName, "cp", "$remoteDir/$file", $tmpRemote)
        Invoke-AdbChecked -ArgList @("pull", $tmpRemote, "$backupDir\$file")
        Invoke-AdbChecked -ArgList @("shell", "rm", $tmpRemote)

        $localPath = "$backupDir\$file"
        if ((Test-Path $localPath) -and ((Get-Item $localPath).Length -gt 0)) {
            Write-Host "OK: $file -> $localPath ($((Get-Item $localPath).Length) bytes)"
            $pulledAny = $true
        } else {
            throw "Backup FAILED for $file - pulled file is missing or empty. Do not install until this is fixed."
        }
    }

    if (-not $pulledAny) {
        throw "No database files were found on device at all - refusing to treat this as a successful backup. Confirm the app is installed and has been run at least once."
    }

    Write-Host ""
    Write-Host "Backup complete: $backupDir"
    exit 0
} catch {
    Write-Error $_
    exit 1
}
