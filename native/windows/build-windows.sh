#!/bin/sh
# Builds HandTop's Windows package for the Linux inside HandTop (arm64, glibc):
#   - box64 with HandTop's mprotect retry (Android refuses "execmod"; see box64-mprotect-retry.c);
#   - Wine for x86_64 in WoW64 mode (Kron4ek's build): 64- and 32-bit Windows programs without
#     32-bit Linux libraries;
#   - libgcc_s.so.1 for x86_64 (lib/x86_64): Wine's ntdll.so needs it, and box64 runs it as x86
#     code (it is not one of the libraries box64 replaces with native ones);
#   - HandTop's commands: wine, wineserver, handtop-windows (bin/).
#
# Runs inside a glibc distribution (as root, the default in HandTop): Debian 13, Ubuntu 26.04
# or Fedora. box64 must not need a glibc newer than Debian 13's (GLIBC_MAX), so the package
# works on every distribution HandTop offers; the build stops if it does.
# Needs: a C compiler, cmake, make, curl, xz, binutils (objdump, nm, strip), bsdtar (libarchive-tools).
#
# Packs opt/handtop-windows into $OUT/handtop-windows-<version>-arm64.tar.xz, the file HandTop
# downloads (see WindowsPackage.kt), and prints its size and SHA-256.
#
# Local copies instead of downloads: BOX64_TARBALL=<v0.4.4.tar.gz> WINE_TARBALL=<wine...tar.xz>
# LIBGCC_DEB=<libgcc-s1-amd64-cross...deb>.
set -eu

BOX64_VERSION=0.4.4
BOX64_URL=https://github.com/ptitSeb/box64/archive/refs/tags/v$BOX64_VERSION.tar.gz
BOX64_SHA256=99c6de4f509e46ab1de15df740d0e0ea338a7790efa3f67510dfbb975cc24029
WINE_VERSION=11.0
WINE_URL=https://github.com/Kron4ek/Wine-Builds/releases/download/$WINE_VERSION/wine-$WINE_VERSION-amd64-wow64.tar.xz
WINE_SHA256=39574efa1132c3ca0d5c77dd2eddbe4a49cca0d6cc2c290ff4924493a1c40314
WINE_SOURCE=https://dl.winehq.org/wine/source/$WINE_VERSION/wine-$WINE_VERSION.tar.xz
# Fedora has no package with an x86_64 libgcc_s, so the package brings Ubuntu's (GCC 16).
LIBGCC_VERSION=16-20260322-1ubuntu1cross1
LIBGCC_URL=http://archive.ubuntu.com/ubuntu/pool/main/g/gcc-16-cross/libgcc-s1-amd64-cross_${LIBGCC_VERSION}_all.deb
LIBGCC_SHA256=081d2dcdd0ec5265b0f073ce3333ce8724519feab7fb76434b9a41c5d0fba5ec
LIBGCC_SOURCE=https://launchpad.net/ubuntu/+source/gcc-16-cross/9ubuntu1
# Bump when the package changes without a new box64 or Wine (scripts, fixes).
PACKAGE_REVISION=7
VERSION=$WINE_VERSION-$BOX64_VERSION-$PACKAGE_REVISION
GLIBC_MAX=2.41

WORK=${WORK:-/root/windows-build}
OUT=${OUT:-$WORK}
JOBS=${JOBS:-$(nproc)}
HERE=$(cd "$(dirname "$0")" && pwd)
STAGE=$WORK/stage
PKG=$STAGE/opt/handtop-windows
ASSET=handtop-windows-$VERSION-arm64.tar.xz

step() { echo; echo "=== $(date '+%H:%M:%S') $*"; }

# fetch <url> <sha256> <file> [local copy]
fetch() {
    if [ -n "${4:-}" ]; then cp "$4" "$3"; elif [ ! -f "$3" ]; then curl -fL --retry 3 -o "$3.part" "$1" && mv "$3.part" "$3"; fi
    if [ "$2" = PIN_ME ]; then
        echo "not pinned yet: $(basename "$3") $(sha256sum "$3" | cut -d' ' -f1)" >&2
        exit 1
    fi
    echo "$2  $3" | sha256sum -c -
}

mkdir -p "$WORK" "$OUT"
cd "$WORK"

step "sources"
fetch "$BOX64_URL" "$BOX64_SHA256" "$WORK/box64-$BOX64_VERSION.tar.gz" "${BOX64_TARBALL:-}"
fetch "$WINE_URL" "$WINE_SHA256" "$WORK/wine-$WINE_VERSION-amd64-wow64.tar.xz" "${WINE_TARBALL:-}"
LIBGCC_DEB_FILE=$WORK/$(basename "$LIBGCC_URL")
fetch "$LIBGCC_URL" "$LIBGCC_SHA256" "$LIBGCC_DEB_FILE" "${LIBGCC_DEB:-}"

step "box64 $BOX64_VERSION"
rm -rf "$WORK/box64-$BOX64_VERSION"
tar -xzf "$WORK/box64-$BOX64_VERSION.tar.gz"
cd "$WORK/box64-$BOX64_VERSION"
mkdir -p handtop
cp "$HERE/box64-mprotect-retry.c" handtop/
cat "$HERE/box64-handtop.cmake" >> CMakeLists.txt
# Wine's Wayland clipboard needs wl_data_source's events wrapped (copying crashed with SIGILL).
patch -p1 < "$HERE/box64-wl-data-source.patch"
# Symbols newer than Debian 13's glibc are bound to their old versions (see the header).
cmake -S . -B build -D ARM64=1 -D ARM_DYNAREC=ON -D NOGIT=1 -D CMAKE_BUILD_TYPE=RelWithDebInfo \
    -D CMAKE_C_FLAGS="-include $HERE/box64-glibc-compat.h"
cmake --build build -j "$JOBS"
BOX64=$WORK/box64-$BOX64_VERSION/build/box64

step "checks"
nm "$BOX64" | grep -q ' __wrap_mprotect$' || { echo "box64 lacks HandTop's mprotect retry" >&2; exit 1; }
needed=$(objdump -T "$BOX64" | grep -o 'GLIBC_[0-9][0-9.]*' | sed 's/GLIBC_//' | sort -uV | tail -n 1)
echo "newest glibc symbol: $needed (allowed: $GLIBC_MAX)"
[ "$(printf '%s\n%s\n' "$needed" "$GLIBC_MAX" | sort -V | tail -n 1)" = "$GLIBC_MAX" ] ||
    { echo "box64 needs glibc $needed, newer than Debian 13's $GLIBC_MAX: build on Debian 13" >&2; exit 1; }

step "package"
rm -rf "$STAGE"
mkdir -p "$PKG/bin" "$PKG/etc" "$PKG/wine" "$PKG/lib/x86_64" "$PKG/LICENSES"
strip -o "$PKG/bin/box64" "$BOX64"
tar -xJf "$WORK/wine-$WINE_VERSION-amd64-wow64.tar.xz" -C "$PKG/wine" --strip-components=1
# Headers and import libraries are for building Windows programs, not for running them.
rm -rf "$PKG/wine/include"
find "$PKG/wine/lib/wine" -name '*.a' -delete
# A .deb is an ar archive; bsdtar reads it and the compressed data.tar inside.
bsdtar -xOf "$LIBGCC_DEB_FILE" 'data.tar.*' | bsdtar -xOf - ./usr/x86_64-linux-gnu/lib/libgcc_s.so.1 > "$PKG/lib/x86_64/libgcc_s.so.1"
[ -s "$PKG/lib/x86_64/libgcc_s.so.1" ] || { echo "no libgcc_s.so.1 in $LIBGCC_DEB_FILE" >&2; exit 1; }
cp "$HERE/bin/wine" "$HERE/bin/wineserver" "$HERE/bin/handtop-windows" "$PKG/bin/"
chmod 755 "$PKG/bin/"*
cp "$HERE/box64rc" "$PKG/etc/box64rc"
cp "$WORK/box64-$BOX64_VERSION/LICENSE" "$PKG/LICENSES/box64-LICENSE"
cp /usr/share/common-licenses/LGPL-2.1 "$PKG/LICENSES/wine-LGPL-2.1" 2>/dev/null ||
    curl -fL --retry 3 -o "$PKG/LICENSES/wine-LGPL-2.1" https://www.gnu.org/licenses/old-licenses/lgpl-2.1.txt
cp /usr/share/common-licenses/GPL-3 "$PKG/LICENSES/libgcc-GPL-3" 2>/dev/null ||
    curl -fL --retry 3 -o "$PKG/LICENSES/libgcc-GPL-3" https://www.gnu.org/licenses/gpl-3.0.txt
cp "$HERE/gcc-runtime-exception.txt" "$PKG/LICENSES/libgcc-runtime-exception"
cat > "$PKG/LICENSES/README" <<EOF
box64 $BOX64_VERSION (MIT, box64-LICENSE): $BOX64_URL
  built with HandTop's additions: https://github.com/Samsoft-Development/handtop/tree/main/native/windows
Wine $WINE_VERSION (LGPL 2.1 or later, wine-LGPL-2.1): source $WINE_SOURCE
  binaries built by Kron4ek: https://github.com/Kron4ek/Wine-Builds (release $WINE_VERSION)
lib/x86_64/libgcc_s.so.1 (GPL 3 or later with the GCC Runtime Library Exception 3.1:
  libgcc-GPL-3, libgcc-runtime-exception): Ubuntu's libgcc-s1-amd64-cross $LIBGCC_VERSION,
  $LIBGCC_URL
  source: $LIBGCC_SOURCE (GCC 16: https://gcc.gnu.org/)
EOF
echo "$VERSION" > "$PKG/VERSION"

step "pack"
rm -f "$OUT/$ASSET"
XZ_OPT="-6 -T4" tar --hard-dereference --owner=0 --group=0 -C "$STAGE" -cJf "$OUT/$ASSET" opt/handtop-windows
echo
echo "$ASSET $(stat -c %s "$OUT/$ASSET") $(sha256sum "$OUT/$ASSET" | cut -d' ' -f1)"
