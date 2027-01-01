# Run from PowerShell with JDK 17 and Android SDK 35 or the local .tools installation.
[CmdletBinding()]
param([switch] $Connected)
$ErrorActionPreference = 'Stop'
$oldJava = $env:JAVA_HOME
$oldSdk = $env:ANDROID_HOME
Push-Location $PSScriptRoot
try {
    if (!$env:JAVA_HOME -and (Test-Path '.tools/jdk17.0.21_1/bin/java.exe')) {
        $env:JAVA_HOME = "$PSScriptRoot\.tools\jdk17.0.21_1"
    }
    if (!$env:ANDROID_HOME -and (Test-Path '.tools/platforms/android-35/android.jar')) {
        $env:ANDROID_HOME = "$PSScriptRoot\.tools"
    }
    $tasks = @('assembleDebug', 'testDebugUnitTest', 'lintDebug', 'assembleRelease')
    if ($Connected) { $tasks += 'connectedDebugAndroidTest' }
    & .\gradlew.bat --max-workers=4 @tasks
    if ($LASTEXITCODE -ne 0) { throw "Gradle verification failed ($LASTEXITCODE)" }
} finally {
    $env:JAVA_HOME = $oldJava
    $env:ANDROID_HOME = $oldSdk
    Pop-Location
}
