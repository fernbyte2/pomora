# Start the pomodoro emulator, install and launch the Pomora app.
# Usage:
#   .\tools\test_on_emulator.ps1            # windowed emulator
#   .\tools\test_on_emulator.ps1 -Headless  # no window (CI / remote)
#   .\tools\test_on_emulator.ps1 -NoInstall # only start the emulator

param(
    [switch]$Headless,
    [switch]$NoInstall
)

$ErrorActionPreference = 'Stop'

$env:JAVA_HOME = 'D:\Work\jdk\jdk-21.0.2'
$env:ANDROID_HOME = 'D:\Work\android-sdk'
$env:ANDROID_SDK_ROOT = 'D:\Work\android-sdk'
$env:ANDROID_AVD_HOME = 'D:\Work\.android\avd'

$adb = Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe'
$apk = Join-Path $PSScriptRoot '..\app\build\outputs\apk\debug\app-debug.apk'

if (-not $NoInstall -and -not (Test-Path $apk)) {
    throw "APK not found: $apk  (build it first: .\gradlew.bat :app:assembleDebug)"
}

& $adb start-server | Out-Null

$running = (& $adb devices) -match 'emulator-\d+\s+device'
if (-not $running) {
    $emuArgs = @(
        '-avd', 'pomodoro_api37',
        '-no-audio', '-no-boot-anim', '-no-snapshot',
        '-gpu', 'swiftshader_indirect'
    )
    if ($Headless) { $emuArgs += '-no-window' }

    Write-Host 'Starting emulator pomodoro_api37 ...'
    Start-Process -FilePath (Join-Path $env:ANDROID_HOME 'emulator\emulator.exe') -ArgumentList $emuArgs

    Write-Host 'Waiting for device ...'
    & $adb wait-for-device

    $deadline = (Get-Date).AddMinutes(5)
    do {
        Start-Sleep -Seconds 3
        $boot = ((& $adb shell getprop sys.boot_completed 2>$null) -join '').Trim()
    } while ($boot -ne '1' -and (Get-Date) -lt $deadline)

    if ($boot -ne '1') { throw 'Emulator boot timeout (5 min)' }
    Write-Host 'Emulator is ready.'
} else {
    Write-Host 'Reusing the running emulator.'
}

if (-not $NoInstall) {
    Write-Host 'Installing APK ...'
    & $adb install -r $apk
    Write-Host 'Launching app ...'
    & $adb shell am start -n io.github.fernbyte2.pomora/.MainActivity
    Write-Host ''
    Write-Host 'Useful commands:'
    Write-Host "  logcat:  $adb logcat -s AndroidRuntime:E"
    Write-Host "  kill:    $adb emu kill"
}
