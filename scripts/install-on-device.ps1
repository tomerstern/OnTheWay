<#
.SYNOPSIS
  The only sanctioned way to put a new build of OnTheWay on the physical device. Backs up the
  on-device DB first, aborts without installing if that backup failed for any reason, and only then
  builds+installs+launches - so skipping the backup before an install is no longer possible by hand.

.DESCRIPTION
  Per CLAUDE.md's data-safety rule: every install, including quick debug iterations, must go through
  this script. Never call `gradlew installDebug` or `adb install` directly.

  Deliberately does NOT set `$ErrorActionPreference = "Stop"` at the script level, for the same
  reason backup-device-db.ps1 doesn't: that preference is inherited by backup-device-db.ps1 when
  it's invoked below via `&` (same PowerShell session, not a separate process), which would
  reintroduce the exact stderr-wrapping bug backup-device-db.ps1 itself was fixed for - adb's own
  success-path progress text written to stderr would abort the backup after its first file again,
  one level up. `$LASTEXITCODE` is checked explicitly after every native command instead; cmdlets
  that matter (Get-ChildItem, Rename-Item) use `-ErrorAction Stop` individually so a real failure
  there still aborts instead of silently continuing.

.PARAMETER Description
  Short, kebab-case-ish description appended to the backup folder's timestamp, e.g.
  "pull-refresh-shrink-pivot-fix" -> C:\Dev\OnTheWay\backups\<timestamp>-pull-refresh-shrink-pivot-fix\.
  Optional; the backup is still timestamp-named without it.
#>

param(
    [string]$Description = ""
)

$repoRoot = "C:\Dev\OnTheWay"
$packageName = "com.tomer.ontheway"

$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:Path = "$env:JAVA_HOME\bin;C:\Users\tomer\AppData\Local\Android\Sdk\platform-tools;$env:Path"

try {
    Set-Location $repoRoot -ErrorAction Stop

    # --- Step 1: backup. Must succeed before anything below runs. ---
    $existingBackups = Get-ChildItem "$repoRoot\backups" -Directory -ErrorAction SilentlyContinue | ForEach-Object { $_.Name }

    & "$repoRoot\scripts\backup-device-db.ps1"
    $backupExitCode = $LASTEXITCODE

    if ($backupExitCode -ne 0) {
        throw "ABORTING INSTALL: backup-device-db.ps1 failed (exit code $backupExitCode). The on-device database was not safely backed up, so no install will be attempted. Fix the backup failure above and re-run this script."
    }

    # Identify the backup folder this run just created (the one new timestamp directory), to rename
    # it with -Description if given. Done by diffing directory listings rather than trusting a
    # hardcoded "most recent" pick, in case two installs race within the same second.
    $newBackupDir = Get-ChildItem "$repoRoot\backups" -Directory -ErrorAction Stop |
        Where-Object { $existingBackups -notcontains $_.Name } |
        Select-Object -First 1

    if (-not $newBackupDir) {
        throw "ABORTING INSTALL: backup-device-db.ps1 reported success but no new backup folder was found under $repoRoot\backups. Refusing to install without a confirmed backup."
    }

    if ($Description) {
        $renamedLeaf = "$($newBackupDir.Name)-$Description"
        Rename-Item -Path $newBackupDir.FullName -NewName $renamedLeaf -ErrorAction Stop
        $backupPath = "$repoRoot\backups\$renamedLeaf"
    } else {
        $backupPath = $newBackupDir.FullName
    }

    Write-Host ""
    Write-Host "Backup confirmed: $backupPath"
    Write-Host ""

    # --- Step 2: build + install. Only reached if the backup above actually succeeded. ---
    & "$repoRoot\gradlew.bat" ":app:installDebug" "--no-configuration-cache"
    if ($LASTEXITCODE -ne 0) {
        throw "gradlew :app:installDebug failed with exit code $LASTEXITCODE"
    }

    # --- Step 3: relaunch so the new build is what's actually running. ---
    & adb shell am force-stop $packageName
    & adb shell am start -n "$packageName/.MainActivity"
    if ($LASTEXITCODE -ne 0) {
        throw "adb shell am start failed with exit code $LASTEXITCODE"
    }

    Write-Host ""
    Write-Host "Installed and launched. Backup for this install: $backupPath"
    exit 0
} catch {
    Write-Error $_
    exit 1
}
