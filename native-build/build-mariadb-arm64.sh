#!/usr/bin/env bash
set -euo pipefail

# Cross-compiles MariaDB 10.11 LTS server (mariadbd) for Android ARM64 (arm64-v8a)
# using two-stage CMake (host import_executables + Android NDK target).

OUT_ARG="${1:-/out}"
mkdir -p "${OUT_ARG}"
OUT_MAIN="$(cd "${OUT_ARG}" && pwd)"
OUT_JNILIBS="${OUT_MAIN}/jniLibs/arm64-v8a"
OUT_SHARE="${OUT_MAIN}/assets/mariadb_share"

BUILD_DIR="/tmp/mariadb-android-build"
PREFIX="${BUILD_DIR}/prefix"
MARIADB_VERSION="10.11.10"
TARGET="aarch64-linux-android"
API=26
JOBS="$(nproc)"
TOOLCHAIN="${ANDROID_NDK_HOME}/toolchains/llvm/prebuilt/linux-x86_64"

export PATH="${TOOLCHAIN}/bin:${PATH}"

rm -rf "${BUILD_DIR}"
mkdir -p "${BUILD_DIR}" "${PREFIX}" "${OUT_JNILIBS}" "${OUT_SHARE}"
cd "${BUILD_DIR}"

echo "[1/6] Building static zlib 1.3.1..."
curl -fL -o zlib.tar.gz "https://github.com/madler/zlib/releases/download/v1.3.1/zlib-1.3.1.tar.gz"
tar -xzf zlib.tar.gz
pushd zlib-1.3.1
CC="${TOOLCHAIN}/bin/${TARGET}${API}-clang" \
AR="${TOOLCHAIN}/bin/llvm-ar" \
RANLIB="${TOOLCHAIN}/bin/llvm-ranlib" \
CHOST="${TARGET}" ./configure --prefix="${PREFIX}" --static
make -j"${JOBS}"
make install
popd

echo "[2/6] Building static OpenSSL 3.3.2..."
curl -fL -o openssl.tar.gz "https://github.com/openssl/openssl/releases/download/openssl-3.3.2/openssl-3.3.2.tar.gz"
tar -xzf openssl.tar.gz
pushd openssl-3.3.2
(
  unset CC CXX AR RANLIB CFLAGS LDFLAGS LIBS
  export PATH="${TOOLCHAIN}/bin:${PATH}"
  export ANDROID_NDK_ROOT="${ANDROID_NDK_HOME}"
  ./Configure android-arm64 -D__ANDROID_API__="${API}" --prefix="${PREFIX}" no-shared no-tests
  make -j"${JOBS}"
  make install_sw
)
popd

echo "[3/6] Building static PCRE2 10.44..."
curl -fL -o pcre2.tar.gz "https://github.com/PCRE2Project/pcre2/releases/download/pcre2-10.44/pcre2-10.44.tar.gz"
tar -xzf pcre2.tar.gz
pushd pcre2-10.44
CC="${TOOLCHAIN}/bin/${TARGET}${API}-clang" \
AR="${TOOLCHAIN}/bin/llvm-ar" \
RANLIB="${TOOLCHAIN}/bin/llvm-ranlib" \
./configure --host="${TARGET}" --prefix="${PREFIX}" --enable-static --disable-shared --disable-pcre2grep-jit
make -j"${JOBS}"
make install
popd

echo "[4/6] Downloading & patching MariaDB ${MARIADB_VERSION}..."
curl -fL -o mariadb.tar.gz "https://archive.mariadb.org/mariadb-${MARIADB_VERSION}/source/mariadb-${MARIADB_VERSION}.tar.gz"
tar -xzf mariadb.tar.gz
SRC_DIR="${BUILD_DIR}/mariadb-${MARIADB_VERSION}"

# Android Bionic source compatibility patches (from termux-packages/packages/mariadb)
python3 - "${SRC_DIR}" <<'PYEOF'
import pathlib, sys

src = pathlib.Path(sys.argv[1])

tpool = src / "tpool" / "tpool_generic.cc"
if tpool.exists():
    txt = tpool.read_text()
    txt = txt.replace("#elif defined __linux__", "#elif defined __linux__ && !defined(__ANDROID__)")
    tpool.write_text(txt)

rdtsc = src / "include" / "my_rdtsc.h"
if rdtsc.exists():
    txt = rdtsc.read_text()
    txt = txt.replace(
        "# if __has_builtin(__builtin_readcyclecounter)",
        "# if __has_builtin(__builtin_readcyclecounter) && !defined(__ANDROID__)"
    )
    txt = txt.replace(
        "# if __has_builtin(__builtin_readcyclecounter) && !defined (__aarch64__) && !(defined(__linux__) && defined(__riscv))",
        "# if __has_builtin(__builtin_readcyclecounter) && !defined (__aarch64__) && !(defined(__linux__) && defined(__riscv)) && !defined(__ANDROID__)"
    )
    rdtsc.write_text(txt)
PYEOF

echo "[5/6] Stage 1: Host tools build (import_executables.cmake)..."
mkdir -p "${BUILD_DIR}/host-build"
cmake -S "${SRC_DIR}" -B "${BUILD_DIR}/host-build" -G Ninja \
  -DCMAKE_BUILD_TYPE=Release \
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

echo "[6/6] Stage 2: Android ARM64 cross-compile..."
export PATH="${BUILD_DIR}/host-build/strings:${PATH}"
mkdir -p "${BUILD_DIR}/android-build"
cmake -S "${SRC_DIR}" -B "${BUILD_DIR}/android-build" -G Ninja \
  -DCMAKE_TOOLCHAIN_FILE="${ANDROID_NDK_HOME}/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=arm64-v8a \
  -DANDROID_PLATFORM=android-26 \
  -DANDROID_STL=c++_static \
  -DIMPORT_EXECUTABLES="${BUILD_DIR}/host-build/import_executables.cmake" \
  -DHAVE_SYSTEM_LIBFMT_EXITCODE=0 \
  -DSTAT_EMPTY_STRING_BUG_EXITCODE=0 \
  -DLSTAT_FOLLOWS_SLASHED_SYMLINK_EXITCODE=0 \
  -DMASK_LONGDOUBLE_EXITCODE=1 \
  -DHAVE_UCONTEXT_H=False \
  -DSTACK_DIRECTION=-1 \
  -DWITH_WSREP=False \
  -DWITH_JEMALLOC=OFF \
  -DWITH_MARIABACKUP=OFF \
  -DWITH_READLINE=OFF \
  -DWITH_UNIT_TESTS=OFF \
  -DWITH_EMBEDDED_SERVER=OFF \
  -DWITH_ICONV=OFF \
  -DWITH_INNODB_BZIP2=OFF \
  -DWITH_INNODB_LZ4=OFF \
  -DWITH_INNODB_LZMA=OFF \
  -DWITH_INNODB_LZO=OFF \
  -DWITH_INNODB_SNAPPY=OFF \
  -DWITH_ZLIB=system \
  -DZLIB_INCLUDE_DIR="${PREFIX}/include" \
  -DZLIB_LIBRARY="${PREFIX}/lib/libz.a" \
  -DWITH_SSL=system \
  -DOPENSSL_ROOT_DIR="${PREFIX}" \
  -DOPENSSL_INCLUDE_DIR="${PREFIX}/include" \
  -DOPENSSL_SSL_LIBRARY="${PREFIX}/lib/libssl.a" \
  -DOPENSSL_CRYPTO_LIBRARY="${PREFIX}/lib/libcrypto.a" \
  -DWITH_PCRE=system \
  -DPCRE2_INCLUDE_DIR="${PREFIX}/include" \
  -DPCRE2_LIBRARY="${PREFIX}/lib/libpcre2-8.a" \
  -DWITH_EXTRA_CHARSETS=complex \
  -DPLUGIN_DISKS=NO \
  -DPLUGIN_AUTH_PAM=NO \
  -DPLUGIN_AUTH_GSSAPI=NO \
  -DPLUGIN_AUTH_GSSAPI_CLIENT=OFF \
  -DPLUGIN_GSSAPI=OFF \
  -DPLUGIN_SERVER_AUDIT=NO \
  -DPLUGIN_PERFSCHEMA=NO \
  -DPLUGIN_ARCHIVE=NO \
  -DPLUGIN_BLACKHOLE=NO \
  -DPLUGIN_CONNECT=NO \
  -DPLUGIN_DAEMON_EXAMPLE=NO \
  -DPLUGIN_EXAMPLE=NO \
  -DPLUGIN_FEDERATED=NO \
  -DPLUGIN_FEDERATEDX=NO \
  -DPLUGIN_MROONGA=NO \
  -DPLUGIN_ROCKSDB=NO \
  -DPLUGIN_SPIDER=NO \
  -DPLUGIN_SPHINX=NO \
  -DPLUGIN_TOKUDB=NO \
  -DBISON_EXECUTABLE="$(command -v bison)" \
  -DGIT_EXECUTABLE="$(command -v git)" \
  -DCMAKE_C_FLAGS="-Dushort=u_short" \
  -DCMAKE_CXX_FLAGS="-Dushort=u_short -Wno-register"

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
