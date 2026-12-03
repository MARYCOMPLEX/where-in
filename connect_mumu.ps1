# One-click helper to install & launch Where-In (食途纯移动端) on MuMu "母体-1" (port 16416).
$ErrorActionPreference = "Continue"
$Serial = "127.0.0.1:16416"

$Adb = "adb"
if (-not (Get-Command adb -ErrorAction SilentlyContinue)) {
    $Candidate = "G:\MigratedFromC\Users\14158\AppData\Local\Android\Sdk\platform-tools\adb.exe"
    if (Test-Path $Candidate) { $Adb = $Candidate }
}

& $Adb connect $Serial
$ApkPath = Join-Path $PSScriptRoot "app\build\outputs\apk\debug\app-debug.apk"
if (Test-Path $ApkPath) {
    & $Adb -s $Serial install -r $ApkPath
    & $Adb -s $Serial shell am start -n com.foodagent.app/.MainActivity
    Write-Host "Where-In (食途) installed and launched on MuMu ($Serial)!" -ForegroundColor Green
} else {
    Write-Host "APK not found at $ApkPath. Run .\gradlew.bat assembleDebug first." -ForegroundColor Yellow
}
