[CmdletBinding()]
param([string]$Serial, [switch]$Emulator)
$ErrorActionPreference = 'Stop'
$oldJava = $env:JAVA_HOME
$oldSdk = $env:ANDROID_HOME
$oldAvd = $env:ANDROID_AVD_HOME
Push-Location $PSScriptRoot
try {
    if (!$env:JAVA_HOME -and (Test-Path '.tools/jdk17.0.21_1/bin/java.exe')) {
        $env:JAVA_HOME = "$PSScriptRoot\.tools\jdk17.0.21_1"
    }
    if ($Emulator -or (!$env:ANDROID_HOME -and (Test-Path '.tools/platform-tools/adb.exe'))) {
        $env:ANDROID_HOME = "$PSScriptRoot\.tools"
    }
    if (!$env:ANDROID_HOME) { $env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk" }
    $adb = "$env:ANDROID_HOME\platform-tools\adb.exe"
    if (!(Test-Path $adb)) { throw 'Install Android SDK Platform Tools and set ANDROID_HOME.' }
    if ($Emulator) {
        $env:ANDROID_AVD_HOME = "$PSScriptRoot\.tools\avd"
        if (!(Test-Path "$env:ANDROID_AVD_HOME\Dot35.ini")) {
            throw 'Start a virtual device in Android Studio and run this script without -Emulator.'
        }
        $Serial = 'emulator-5554'
        if ((& $adb devices) -match '^emulator-5554\s') {
            if (!((& $adb -s $Serial emu avd name) -contains 'Dot35')) {
                throw 'Port 5554 is occupied by another emulator. Use -Serial to select it explicitly.'
            }
        } else {
            Start-Process -FilePath "$env:ANDROID_HOME\emulator\emulator.exe" -ArgumentList '-avd Dot35 -port 5554 -no-snapshot -gpu swiftshader_indirect'
        }
        $limit = (Get-Date).AddMinutes(4)
        do {
            Start-Sleep -Seconds 2
            if ((Get-Date) -gt $limit) { throw 'Emulator did not boot in time.' }
            $ready = ((& $adb devices) -match '^emulator-5554\s+device') -and ((& $adb -s $Serial shell getprop sys.boot_completed) -eq '1')
        } until ($ready)
    }
    if (!$Serial) {
        $online = @(& $adb devices | Where-Object { $_ -match '^\S+\s+device$' })
        if ($online.Count -ne 1) { throw 'Connect one authorized device or supply -Serial using adb devices.' }
        $Serial = ($online[0] -split '\s+')[0]
    }
    & .\gradlew.bat --max-workers=4 assembleDebug
    if ($LASTEXITCODE) { throw 'Build failed.' }
    & $adb -s $Serial install -r app/build/outputs/apk/debug/app-debug.apk
    if ($LASTEXITCODE) { throw 'Install failed. Check the device and app signature.' }
    & $adb -s $Serial shell am start -W -n com.akshat.dotfiles/.MainActivity
    if ($LASTEXITCODE) { throw 'Launch failed.' }
} finally {
    $env:JAVA_HOME = $oldJava
    $env:ANDROID_HOME = $oldSdk
    $env:ANDROID_AVD_HOME = $oldAvd
    Pop-Location
}
