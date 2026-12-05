#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
APP_MAIN_DIR="$(cd "${SCRIPT_DIR}/../app/src/main" && pwd)"

echo "Building Docker NDK toolchain image..."
docker build -t laragon-android-ndk "${SCRIPT_DIR}"

echo "Cross-compiling PHP & MariaDB ARM64 into ${APP_MAIN_DIR}..."
docker run --rm \
  -v "${APP_MAIN_DIR}:/out" \
  -v "${SCRIPT_DIR}:/scripts:ro" \
  laragon-android-ndk \
  bash -c "bash /scripts/build-php-arm64.sh /out/jniLibs/arm64-v8a && bash /scripts/build-mariadb-arm64.sh /out"

echo "Rebuilding Laragon Android APK..."
cd "${SCRIPT_DIR}/.."
./gradlew assembleDebug
