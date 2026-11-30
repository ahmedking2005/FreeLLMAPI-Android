#!/bin/bash
# Prepares the Android Node.js runtime inside app/src/main/jniLibs/arm64-v8a/.
#
# Source: Termux packages (packages.termux.dev, aarch64) — the exact route
# upstream documents in docs/en/install/02-android-termux.md:
#   nodejs-lts 24.22.3 + its declared dependencies (libc++, openssl, c-ares,
#   libicu, libsqlite, zlib), downloaded as .deb and extracted under tools/.
#
# The node binary is installed under the name libnodebin.so so Android
# extracts it into nativeLibraryDir, the only location an app may execve()
# from under Android 10+ W^X rules. Dependency libraries keep their exact
# ELF SONAMEs as filenames (libcrypto.so.3, libicu*.so.79, …) because the
# Android linker looks them up by those names via LD_LIBRARY_PATH.
#
# SPLIT STAGING (packaging incident, 2026-11-30): AGP's mergeNativeLibs
# silently drops jniLibs files whose names do not end in exactly ".so" —
# the versioned libs (libssl.so.3, libicu*.so.79, libz.so.1, …) never
# reached the first locally built APK, and Node would have failed to
# start on-device. So: plain ".so" libs ship in jniLibs (extracted to
# nativeLibraryDir by the installer), while versioned libs ship as
# assets/native-libs/arm64-v8a/ and NodeRuntime extracts them into
# app-private storage at first run; LD_LIBRARY_PATH covers both dirs.
set -e
cd "$(dirname "$0")"
TERMUX_USR="tools/termux-root/data/data/com.termux/files/usr"
DEST="app/src/main/jniLibs/arm64-v8a"
ASSETS="app/src/main/assets/native-libs/arm64-v8a"
mkdir -p "$DEST" "$ASSETS"
rm -f "$DEST"/* "$ASSETS"/*

copy_real() { # $1 = path in termux lib dir (may be a symlink chain), $2 = dest dir
    local src="$TERMUX_USR/lib/$1"
    local real
    real=$(readlink -f "$src")
    cp "$real" "$2/$1"
    chmod 755 "$2/$1"
    echo "  $1 ($(stat -c%s "$2/$1") bytes) -> $2"
}

echo "Node binary:"
cp "$TERMUX_USR/bin/node" "$DEST/libnodebin.so"
chmod 755 "$DEST/libnodebin.so"
echo "  libnodebin.so ($(stat -c%s "$DEST/libnodebin.so") bytes) <- bin/node"

echo "Dependency libraries with plain .so names (jniLibs):"
for lib in libc++_shared.so libcares.so libsqlite3.so; do
    copy_real "$lib" "$DEST"
done
echo "Dependency libraries with versioned SONAMEs (assets, extracted at runtime):"
for lib in libcrypto.so.3 libssl.so.3 \
           libicudata.so.79 libicui18n.so.79 libicuuc.so.79 \
           libz.so.1; do
    copy_real "$lib" "$ASSETS"
done

# CA root bundle (v1.0.1 on-device fix): Termux Node verifies TLS against
# the bundle at its prefix path etc/tls/cert.pem, which does not exist
# inside the app — every provider call failed on-device with
# UNABLE_TO_GET_ISSUER_CERT_LOCALLY. Ship the bundle as an asset;
# NodeRuntime extracts it and points NODE_EXTRA_CA_CERTS + SSL_CERT_FILE
# at it (bundle verified live against generativelanguage.googleapis.com).
CERT_DEST="app/src/main/assets/certs"
mkdir -p "$CERT_DEST"
cp "$TERMUX_USR/etc/tls/cert.pem" "$CERT_DEST/cert.pem"
echo "  cert.pem ($(stat -c%s "$CERT_DEST/cert.pem") bytes) -> $CERT_DEST"
echo "Runtime staged in $DEST + $ASSETS + $CERT_DEST"
