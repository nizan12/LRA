FROM ubuntu:24.04

ENV DEBIAN_FRONTEND=noninteractive
ENV ANDROID_NDK_VERSION=r27c
ENV ANDROID_NDK_HOME=/opt/android-ndk

RUN apt-get update && apt-get install -y --no-install-recommends \
    autoconf automake bison build-essential ca-certificates cmake curl \
    file flex g++ gcc git libncurses-dev libpcre2-dev libssl-dev libtool make \
    ninja-build patchelf pkg-config python3 re2c unzip xz-utils zlib1g-dev \
    && rm -rf /var/lib/apt/lists/*

RUN curl -fL -o /tmp/ndk.zip "https://dl.google.com/android/repository/android-ndk-${ANDROID_NDK_VERSION}-linux.zip" \
    && unzip -q /tmp/ndk.zip -d /opt \
    && mv "/opt/android-ndk-${ANDROID_NDK_VERSION}" "${ANDROID_NDK_HOME}" \
    && rm -f /tmp/ndk.zip

WORKDIR /workspace
