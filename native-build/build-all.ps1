$ErrorActionPreference = "Stop"

$ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$AppMainDir = (Resolve-Path (Join-Path $ScriptDir "..\app\src\main")).Path

Write-Host "Building Docker NDK toolchain image..."
docker build -t laragon-android-ndk $ScriptDir

Write-Host "Cross-compiling PHP & MariaDB ARM64 into $AppMainDir..."
docker run --rm `
  -v "${AppMainDir}:/out" `
  -v "${ScriptDir}:/scripts:ro" `
  laragon-android-ndk `
  bash -c "bash /scripts/build-php-arm64.sh /out/jniLibs/arm64-v8a && bash /scripts/build-mariadb-arm64.sh /out"

Write-Host "Rebuilding Laragon Android APK..."
Set-Location (Join-Path $ScriptDir "..")
.\gradlew.bat assembleDebug
