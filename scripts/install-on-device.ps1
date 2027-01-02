<#
.SYNOPSIS
  The only sanctioned way to put a new build of OnTheWay on the physical devices. Builds once, then on
  every connected device backs up the on-device DB first, and only if that succeeded installs and
  launches - so skipping the backup before an install is no longer possible by hand.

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

.PARAMETER ReplaceReleaseBuild
  Needed once per device that runs the APK from GitHub: its database can't be backed up. The update is in
  place, signed with the same key, so the data stays.

.PARAMETER OnlyModel
  Installs only on this model (e.g. SM-G980F), for a temporary test build. Real versions go on every phone.
#>

param(
    [string]$Description = "",
    [switch]$ReplaceReleaseBuild,
    [string]$OnlyModel = ""
)

$repoRoot = "C:\Dev\OnTheWay"
$packageName = "com.tomer.ontheway"
$apk = "$repoRoot\app\build\outputs\apk\debug\app-debug.apk"

$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:Path = "$env:JAVA_HOME\bin;C:\Users\tomer\AppData\Local\Android\Sdk\platform-tools;$env:Path"

# adb (here and in backup-device-db.ps1) talks to the device named in ANDROID_SERIAL.
function Install-OnDevice {
    param([string]$Serial, [string]$Model)

    $env:ANDROID_SERIAL = $Serial
    Write-Host ""
    Write-Host "=== $Model ==="

    $packageInfo = (& adb shell dumpsys package $packageName) -join "`n"
    if ($LASTEXITCODE -ne 0 -or -not $packageInfo) { throw "could not read the installed packages" }
    $isInstalled = $packageInfo -match "versionName="
    $isDebuggable = $packageInfo -match "flags=\[[^\]]*\bDEBUGGABLE\b"

    # --- Step 1: backup. Must succeed before anything is installed over existing data. ---
    if (-not $isInstalled) {
        Write-Host "Not installed on this device yet, so there is nothing to back up."
    } elseif (-not $isDebuggable -and $ReplaceReleaseBuild) {
        Write-Host "Replacing a release build, whose database can't be backed up (-ReplaceReleaseBuild)."
    } elseif (-not $isDebuggable) {
        throw "a release build is installed, and its database can't be backed up. Nothing was installed. Pass -ReplaceReleaseBuild to update it in place anyway."
    } else {
        $existingBackups = Get-ChildItem "$repoRoot\backups" -Directory -ErrorAction SilentlyContinue | ForEach-Object { $_.Name }
        & "$repoRoot\scripts\backup-device-db.ps1" | Out-Host
        if ($LASTEXITCODE -ne 0) { throw "the backup failed, so nothing was installed" }
        # The one folder this run created, found by comparing listings rather than by "most recent".
        $newBackupDir = Get-ChildItem "$repoRoot\backups" -Directory -ErrorAction Stop |
            Where-Object { $existingBackups -notcontains $_.Name } |
            Select-Object -First 1
        if (-not $newBackupDir) { throw "the backup reported success but left no new folder, so nothing was installed" }
        $leaf = "$($newBackupDir.Name)-$Model"
        if ($Description) { $leaf += "-$Description" }
        Rename-Item -Path $newBackupDir.FullName -NewName $leaf -ErrorAction Stop
        Write-Host "Backup confirmed: $repoRoot\backups\$leaf"
    }

    # --- Step 2: install over the existing app. Never uninstalls, which would delete its data. ---
    & adb install -r $apk | Out-Host
    if ($LASTEXITCODE -ne 0) { throw "adb install failed with exit code $LASTEXITCODE" }

    # --- Step 3: relaunch so the new build is what's actually running. ---
    & adb shell am force-stop $packageName
    & adb shell am start -n "$packageName/.MainActivity" | Out-Host
    if ($LASTEXITCODE -ne 0) { throw "installed, but could not be launched" }
}

try {
    Set-Location $repoRoot -ErrorAction Stop

    # A phone connected both by cable and by Wi-Fi is listed twice, so they are told apart by hardware serial.
    $devices = @{}
    foreach ($line in (& adb devices)) {
        if ($line -match "^(\S+)\tdevice$") {
            $serial = $Matches[1]
            $hardwareSerial = "$(& adb -s $serial shell getprop ro.serialno)".Trim()
            $model = "$(& adb -s $serial shell getprop ro.product.model)".Trim()
            if ($hardwareSerial -and (-not $OnlyModel -or $model -eq $OnlyModel) -and -not $devices.ContainsKey($hardwareSerial)) {
                $devices[$hardwareSerial] = @{ Serial = $serial; Model = $model }
            }
        }
    }
    if ($devices.Count -eq 0) { throw "No device is connected." }
    Write-Host "Connected: $(($devices.Values | ForEach-Object { $_.Model }) -join ', ')"

    & "$repoRoot\gradlew.bat" ":app:assembleDebug" "--no-configuration-cache"
    if ($LASTEXITCODE -ne 0) { throw "gradlew :app:assembleDebug failed with exit code $LASTEXITCODE" }

    $failed = @()
    foreach ($device in $devices.Values) {
        try {
            Install-OnDevice -Serial $device.Serial -Model $device.Model
            Write-Host "Installed and launched on $($device.Model)."
        } catch {
            Write-Host "FAILED on $($device.Model): $_"
            $failed += $device.Model
        }
    }
    if ($failed.Count -gt 0) { throw "Not installed on: $($failed -join ', ')" }
    exit 0
} catch {
    Write-Error $_
    exit 1
} finally {
    Remove-Item Env:\ANDROID_SERIAL -ErrorAction SilentlyContinue
}
