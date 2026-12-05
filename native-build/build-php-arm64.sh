#!/usr/bin/env bash
set -euo pipefail

# Cross-compiles PHP 8.3 (with mysqli, pdo_mysql, mbstring, openssl, sqlite3, zlib)
# for Android ARM64 (aarch64-linux-android26) and outputs jniLibs/arm64-v8a/libphp.so.

OUT_JNILIBS="${1:-/out/jniLibs/arm64-v8a}"
BUILD_DIR="/tmp/php-android-build"
PREFIX="${BUILD_DIR}/prefix"
TOOLCHAIN="${ANDROID_NDK_HOME}/toolchains/llvm/prebuilt/linux-x86_64"
TARGET="aarch64-linux-android"
API=26
JOBS="$(nproc)"

export PATH="${TOOLCHAIN}/bin:${PATH}"
export CC="${TOOLCHAIN}/bin/${TARGET}${API}-clang"
export CXX="${TOOLCHAIN}/bin/${TARGET}${API}-clang++"
export AR="${TOOLCHAIN}/bin/llvm-ar"
export RANLIB="${TOOLCHAIN}/bin/llvm-ranlib"
export STRIP="${TOOLCHAIN}/bin/llvm-strip"
export READELF="${TOOLCHAIN}/bin/llvm-readelf"
export PKG_CONFIG_PATH="${PREFIX}/lib/pkgconfig"

mkdir -p "${BUILD_DIR}" "${PREFIX}" "${OUT_JNILIBS}"
cd "${BUILD_DIR}"

echo "[1/5] Building zlib..."
curl -fL -o zlib.tar.gz "https://zlib.net/zlib-1.3.1.tar.gz"
tar -xzf zlib.tar.gz
pushd zlib-1.3.1
CHOST="${TARGET}" ./configure --prefix="${PREFIX}" --static
make -j"${JOBS}" && make install
popd

echo "[2/5] Building OpenSSL 3.3..."
curl -fL -o openssl.tar.gz "https://github.com/openssl/openssl/releases/download/openssl-3.3.2/openssl-3.3.2.tar.gz"
tar -xzf openssl.tar.gz
pushd openssl-3.3.2
export ANDROID_NDK_ROOT="${ANDROID_NDK_HOME}"
./Configure android-arm64 -D__ANDROID_API__="${API}" --prefix="${PREFIX}" no-shared no-tests
make -j"${JOBS}" && make install_sw
popd

echo "[3/5] Building Oniguruma (mbstring)..."
curl -fL -o onig.tar.gz "https://github.com/kkos/oniguruma/releases/download/v6.9.9/onig-6.9.9.tar.gz"
tar -xzf onig.tar.gz
pushd onig-6.9.9
./configure --host="${TARGET}" --prefix="${PREFIX}" --enable-static --disable-shared
make -j"${JOBS}" && make install
popd

echo "[4/5] Building SQLite3..."
curl -fL -o sqlite.tar.gz "https://www.sqlite.org/2024/sqlite-autoconf-3470200.tar.gz"
tar -xzf sqlite.tar.gz
pushd sqlite-autoconf-3470200
./configure --host="${TARGET}" --prefix="${PREFIX}" --enable-static --disable-shared
make -j"${JOBS}" && make install
popd

echo "[5/5] Building PHP 8.3.14 CLI..."
curl -fL -o php.tar.xz "https://www.php.net/distributions/php-8.3.14.tar.xz"
tar -xf php.tar.xz
pushd php-8.3.14
export CFLAGS="-O2 -fPIE -I${PREFIX}/include"
export LDFLAGS="-pie -L${PREFIX}/lib"
export LIBS="-lz -lm -ldl"
export ac_cv_func_getaddrinfo=yes
export ac_cv_c_bigendian_php=no
export php_cv_lib_crypt_crypt=no
export ac_cv_pread=no
export ac_cv_pwrite=no

./configure \
  --host="${TARGET}" \
  --prefix="${PREFIX}" \
  --disable-all \
  --disable-cgi \
  --disable-fpm \
  --disable-phpdbg \
  --enable-cli \
  --enable-ctype \
  --enable-filter \
  --enable-mbstring \
  --enable-mysqlnd \
  --enable-pdo \
  --enable-session \
  --with-mysqli=mysqlnd \
  --with-pdo-mysql=mysqlnd \
  --with-openssl="${PREFIX}" \
  --with-sqlite3="${PREFIX}" \
  --with-pdo-sqlite="${PREFIX}" \
  --with-zlib="${PREFIX}"

make -j"${JOBS}"
"${STRIP}" sapi/cli/php
cp sapi/cli/php "${OUT_JNILIBS}/libphp.so"
chmod 755 "${OUT_JNILIBS}/libphp.so"
popd

echo "=== Verifying libphp.so ==="
file "${OUT_JNILIBS}/libphp.so" || true
"${READELF}" -d "${OUT_JNILIBS}/libphp.so" | grep NEEDED || true
echo "Done! Built ${OUT_JNILIBS}/libphp.so"
