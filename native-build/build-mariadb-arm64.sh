#!/usr/bin/env bash
set -euo pipefail

# Cross-compiles MariaDB 10.11 LTS server (mariadbd) for Android ARM64 (arm64-v8a)
# using two-stage CMake (host import_executables + Android NDK target).

OUT_MAIN="${1:-/out}"
OUT_JNILIBS="${OUT_MAIN}/jniLibs/arm64-v8a"
OUT_SHARE="${OUT_MAIN}/assets/mariadb_share"
BUILD_DIR="/tmp/mariadb-android-build"
MARIADB_VERSION="10.11.10"
JOBS="$(nproc)"
TOOLCHAIN="${ANDROID_NDK_HOME}/toolchains/llvm/prebuilt/linux-x86_64"

mkdir -p "${BUILD_DIR}" "${OUT_JNILIBS}" "${OUT_SHARE}"
cd "${BUILD_DIR}"

echo "[1/3] Downloading MariaDB ${MARIADB_VERSION}..."
curl -fL -o mariadb.tar.gz "https://archive.mariadb.org/mariadb-${MARIADB_VERSION}/source/mariadb-${MARIADB_VERSION}.tar.gz"
tar -xzf mariadb.tar.gz
SRC_DIR="${BUILD_DIR}/mariadb-${MARIADB_VERSION}"

echo "[2/3] Stage 1: Host tools build (import_executables.cmake)..."
mkdir -p "${BUILD_DIR}/host-build"
cmake -S "${SRC_DIR}" -B "${BUILD_DIR}/host-build" -G Ninja \
  -DWITHOUT_SERVER=OFF \
  -DWITH_UNIT_TESTS=OFF \
  -DWITH_MARIABACKUP=OFF \
  -DPLUGIN_COLUMNSTORE=NO \
  -DPLUGIN_MROONGA=NO \
  -DPLUGIN_ROCKSDB=NO \
  -DPLUGIN_TOKUDB=NO \
  -DPLUGIN_SPIDER=NO \
  -DPLUGIN_CONNECT=NO
cmake --build "${BUILD_DIR}/host-build" --target import_executables -j"${JOBS}"

echo "[3/3] Stage 2: Android ARM64 cross-compile..."
mkdir -p "${BUILD_DIR}/android-build"
cmake -S "${SRC_DIR}" -B "${BUILD_DIR}/android-build" -G Ninja \
  -DCMAKE_TOOLCHAIN_FILE="${ANDROID_NDK_HOME}/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=arm64-v8a \
  -DANDROID_PLATFORM=android-26 \
  -DANDROID_STL=c++_static \
  -DIMPORT_EXECUTABLES="${BUILD_DIR}/host-build/import_executables.cmake" \
  -DHAVE_UCONTEXT_H=False \
  -DSTACK_DIRECTION=-1 \
  -DWITH_WSREP=False \
  -DWITH_JEMALLOC=OFF \
  -DWITH_MARIABACKUP=OFF \
  -DWITH_READLINE=OFF \
  -DWITH_UNIT_TESTS=OFF \
  -DWITH_EMBEDDED_SERVER=OFF \
  -DWITH_ZLIB=bundled \
  -DWITH_PCRE=bundled \
  -DWITH_SSL=bundled \
  -DWITH_EXTRA_CHARSETS=complex \
  -DPLUGIN_AUTH_PAM=NO \
  -DPLUGIN_AUTH_GSSAPI=NO \
  -DPLUGIN_AUTH_GSSAPI_CLIENT=OFF \
  -DPLUGIN_SERVER_AUDIT=NO \
  -DPLUGIN_PERFSCHEMA=NO \
  -DPLUGIN_ARCHIVE=NO \
  -DPLUGIN_BLACKHOLE=NO \
  -DPLUGIN_CONNECT=NO \
  -DPLUGIN_FEDERATED=NO \
  -DPLUGIN_FEDERATEDX=NO \
  -DPLUGIN_MROONGA=NO \
  -DPLUGIN_ROCKSDB=NO \
  -DPLUGIN_SPIDER=NO \
  -DPLUGIN_SPHINX=NO \
  -DPLUGIN_TOKUDB=NO \
  -DBISON_EXECUTABLE="$(command -v bison)" \
  -DGIT_EXECUTABLE="$(command -v git)"

cmake --build "${BUILD_DIR}/android-build" --target mariadbd -j"${JOBS}"

"${TOOLCHAIN}/bin/llvm-strip" "${BUILD_DIR}/android-build/sql/mariadbd"
cp "${BUILD_DIR}/android-build/sql/mariadbd" "${OUT_JNILIBS}/libmariadbd.so"
chmod 755 "${OUT_JNILIBS}/libmariadbd.so"

# Copy English error messages, charsets, and bootstrap SQL scripts required by mariadbd
mkdir -p "${OUT_SHARE}/english" "${OUT_SHARE}/charsets" "${OUT_SHARE}/sql"
cp "${BUILD_DIR}/android-build/sql/share/english/errmsg.sys" "${OUT_SHARE}/english/" || true
cp -r "${SRC_DIR}/sql/share/charsets/." "${OUT_SHARE}/charsets/" || true
cp "${SRC_DIR}/scripts/mysql_system_tables.sql" "${OUT_SHARE}/sql/"
cp "${SRC_DIR}/scripts/mysql_system_tables_data.sql" "${OUT_SHARE}/sql/"
cp "${SRC_DIR}/scripts/mysql_performance_tables.sql" "${OUT_SHARE}/sql/" || true

echo "=== Verifying libmariadbd.so ==="
file "${OUT_JNILIBS}/libmariadbd.so" || true
"${TOOLCHAIN}/bin/llvm-readelf" -d "${OUT_JNILIBS}/libmariadbd.so" | grep NEEDED || true
echo "Done! Built ${OUT_JNILIBS}/libmariadbd.so and ${OUT_SHARE}"
