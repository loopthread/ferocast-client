#!/usr/bin/env bash
# Builds an LGPL libmpv + FFmpeg bundle for the desktop app.
#
# The bundle keeps the Ferocast client MIT: mpv is built with -Dgpl=false and
# FFmpeg without --enable-gpl/--enable-nonfree, and both are dynamically linked.
# It is staged into the desktop app as classpath resources by passing
#   -Pferocast.nativeLibmpvDir=_work/native/<platform>
# to Gradle.
#
# Usage: scripts/build-native-libmpv.sh
# Hosts: Linux, macOS, or an MSYS2 MINGW64 shell on Windows.
# Env:   FFMPEG_VERSION, MPV_VERSION, JOBS, NO_ASM=1 to skip FFmpeg x86 asm.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
FFMPEG_VERSION="${FFMPEG_VERSION:-9.1}"
# Ubuntu 24.04 ships libplacebo 6.338; mpv 0.42 requires 7.387, 0.41 accepts 6.338.
MPV_VERSION="${MPV_VERSION:-v0.41.0}"
JOBS="${JOBS:-$( (nproc 2>/dev/null || sysctl -n hw.ncpu 2>/dev/null || echo 4) )}"

case "$(uname -s)" in
    Linux) OS=linux ;;
    Darwin) OS=macos ;;
    MINGW* | MSYS* | CYGWIN*) OS=windows ;;
    *)
        echo "error: unsupported host $(uname -s); run on Linux, macOS, or MSYS2 MINGW64" >&2
        exit 1
        ;;
esac
case "$(uname -m)" in
    x86_64 | amd64) ARCH=x86_64 ;;
    arm64 | aarch64) ARCH=aarch64 ;;
    *)
        echo "error: unsupported architecture $(uname -m)" >&2
        exit 1
        ;;
esac
PLATFORM="$OS-$ARCH"

WORK="$ROOT/_work/native"
SRC="$WORK/src"
BUILD="$WORK/build/$PLATFORM"
PREFIX="$BUILD/ffmpeg"
OUT="$ROOT/_work/native/$PLATFORM"

mkdir -p "$SRC" "$BUILD" "$OUT"

# Meson and ninja are not always installed globally; provision them in a venv.
if ! command -v meson >/dev/null 2>&1 || ! command -v ninja >/dev/null 2>&1; then
    VENV="$WORK/tools/venv"
    if [ ! -x "$VENV/bin/meson" ] || [ ! -x "$VENV/bin/ninja" ]; then
        echo "==> provisioning meson and ninja in $VENV"
        python3 -m venv "$VENV"
        "$VENV/bin/python" -m pip install --quiet --upgrade pip
        "$VENV/bin/python" -m pip install --quiet meson ninja
    fi
    export PATH="$VENV/bin:$PATH"
fi

echo "==> platform $PLATFORM"

# ---------------------------------------------------------------- FFmpeg ----
FFMPEG_SRC="$SRC/ffmpeg-$FFMPEG_VERSION"
if [ ! -d "$FFMPEG_SRC" ]; then
    echo "==> downloading FFmpeg $FFMPEG_VERSION"
    curl -fL --retry 3 -o "$SRC/ffmpeg-$FFMPEG_VERSION.tar.xz" \
        "https://ffmpeg.org/releases/ffmpeg-$FFMPEG_VERSION.tar.xz"
    tar -xf "$SRC/ffmpeg-$FFMPEG_VERSION.tar.xz" -C "$SRC"
fi

if [ ! -f "$PREFIX/lib/pkgconfig/libavcodec.pc" ] && [ ! -f "$PREFIX/lib64/pkgconfig/libavcodec.pc" ]; then
    echo "==> building FFmpeg $FFMPEG_VERSION (LGPL)"
    (
        cd "$FFMPEG_SRC"
        ASM_FLAG="--disable-x86asm"
        if [ "${NO_ASM:-0}" != "1" ] && [ "$ARCH" = "x86_64" ] && { command -v nasm >/dev/null 2>&1 || command -v yasm >/dev/null 2>&1; }; then
            ASM_FLAG=""
        fi
        ./configure \
            --prefix="$PREFIX" \
            --enable-shared --disable-static \
            --disable-programs --disable-doc --disable-debug \
            --disable-gpl --disable-nonfree --disable-version3 \
            --enable-pic $ASM_FLAG \
            --disable-avdevice --disable-autodetect
        make -j"$JOBS"
        make install
    )
else
    echo "==> reusing FFmpeg in $PREFIX"
fi

# ------------------------------------------------------------------- mpv ----
MPV_SRC="$SRC/mpv"
if [ ! -d "$MPV_SRC/.git" ]; then
    echo "==> cloning mpv $MPV_VERSION"
    git clone --depth 1 --branch "$MPV_VERSION" https://github.com/mpv-player/mpv.git "$MPV_SRC"
fi

MPV_BUILD="$BUILD/mpv"
MPV_OPTIONS=(
    --buildtype=release
    -Dgpl=false
    -Dcplayer=false
    -Dlibmpv=true
    -Dlua=disabled
    -Dtests=false
    -Dmanpage-build=disabled
    -Dbuild-date=false
    -Dgl=disabled
    -Dlibarchive=disabled
    -Dlibbluray=disabled
    -Ddvdnav=disabled
    -Dcdda=disabled
    -Ddvbin=disabled
    -Djavascript=disabled
    -Duchardet=disabled
    -Dzimg=disabled
    -Dvapoursynth=disabled
    -Drubberband=disabled
    -Dlcms2=disabled
    -Djpeg=disabled
)
if [ "$OS" = "windows" ]; then
    MPV_OPTIONS+=(-Dwasapi=enabled -Dd3d11=disabled)
fi

echo "==> configuring mpv $MPV_VERSION (LGPL, software rendering)"
PKG_CONFIG_PATH="$PREFIX/lib/pkgconfig${PKG_CONFIG_PATH:+:$PKG_CONFIG_PATH}" \
    meson setup --reconfigure "$MPV_BUILD" "$MPV_SRC" "${MPV_OPTIONS[@]}"
PKG_CONFIG_PATH="$PREFIX/lib/pkgconfig${PKG_CONFIG_PATH:+:$PKG_CONFIG_PATH}" \
    meson compile -C "$MPV_BUILD"

# ---------------------------------------------------------------- bundle ----
echo "==> staging bundle in $OUT"
rm -rf "$OUT"
mkdir -p "$OUT"

copy_sonames() {
    local dir="$1"
    local file base
    for file in "$dir"/*; do
        [ -f "$file" ] || continue
        base="$(basename "$file")"
        case "$base" in
            # Only the soname/install-name level: libfoo.so.1 or libfoo.1.dylib.
            *.so.[0-9]*)
                case "$base" in
                    *.so.[0-9]*.[0-9]*) continue ;;
                esac
                ;;
            *.dylib)
                case "$base" in
                    lib*.dylib) continue ;;
                    lib*.[0-9]*.dylib) ;;
                esac
                ;;
            *.dll) ;;
            *) continue ;;
        esac
        cp -L "$file" "$OUT/$base"
    done
}

copy_sonames "$PREFIX/lib"
[ -d "$PREFIX/bin" ] && copy_sonames "$PREFIX/bin" || true

MPV_LIB=""
for pattern in 'libmpv.so' 'libmpv.[0-9]*.dylib' 'libmpv-[0-9]*.dll' 'libmpv.dll' 'mpv-[0-9]*.dll'; do
    MPV_LIB="$(find "$MPV_BUILD" -maxdepth 1 -name "$pattern" | sort | head -1)"
    [ -n "$MPV_LIB" ] && break
done
if [ -z "$MPV_LIB" ]; then
    echo "error: no libmpv binary found in $MPV_BUILD" >&2
    exit 1
fi
MPV_SONAME=""
if [ "$OS" = "linux" ]; then
    MPV_SONAME="$(readelf -d "$MPV_LIB" | sed -n 's/.*SONAME.*\[\(.*\)\].*/\1/p')"
elif [ "$OS" = "macos" ]; then
    MPV_SONAME="$(otool -D "$MPV_LIB" | tail -n +2 | head -1 | xargs -r basename)"
fi
if [ -n "$MPV_SONAME" ]; then
    cp -L "$MPV_LIB" "$OUT/$MPV_SONAME"
else
    cp -L "$MPV_LIB" "$OUT/$(basename "$MPV_LIB")"
fi

# LGPL compliance material: licence texts, bundled component versions, and where
# the exact corresponding source comes from.
cp "$SRC/ffmpeg-$FFMPEG_VERSION/COPYING.LGPLv2.1" "$OUT/FFmpeg-COPYING.LGPLv2.1.txt"
cp "$MPV_SRC/LICENSE.LGPL" "$OUT/mpv-LICENSE.LGPL.txt"
cp "$MPV_SRC/Copyright" "$OUT/mpv-Copyright.txt"
{
    echo "Ferocast desktop media libraries"
    echo
    echo "This bundle contains dynamically linked LGPL builds:"
    echo "  libmpv $MPV_VERSION (LGPL-2.1 or later, built with -Dgpl=false)"
    echo "  FFmpeg $FFMPEG_VERSION (LGPL-2.1 or later, built without --enable-gpl/--enable-nonfree)"
    echo "  plus the libass and libplacebo runtime libraries needed by libmpv"
    echo
    echo "Corresponding source:"
    echo "  https://github.com/mpv-player/mpv/tree/$MPV_VERSION"
    echo "  https://ffmpeg.org/releases/ffmpeg-$FFMPEG_VERSION.tar.xz"
    echo
    echo "Rebuild with scripts/build-native-libmpv.sh in the ferocast-client repository."
} > "$OUT/LGPL-NOTICE.txt"

if [ "$OS" = "linux" ]; then
    # Keep libass and libplacebo with the bundle: their sonames change between
    # distributions, and libmpv refuses to load against a different major version.
    ldd "$MPV_LIB" | awk '{print $3}' | grep -E '/(libass|libplacebo)\.so\.' | sort -u | while read -r dep; do
        [ -f "$dep" ] && cp -L "$dep" "$OUT/"
    done
fi

if [ "$OS" = "macos" ]; then
    # Index Homebrew dylibs once so @rpath-only dependencies can still be found.
    BREW_PREFIX="$(brew --prefix 2>/dev/null || echo /opt/homebrew)"
    BREW_DYLIB_INDEX="$BUILD/brew-dylibs.txt"
    # Homebrew versioned dylibs are usually symlinks, so do not filter by -type f.
    find "$BREW_PREFIX" -name '*.dylib' > "$BREW_DYLIB_INDEX" 2>/dev/null || true

    # Copy non-system dylib dependencies transitively. The runtime preloads each
    # bundled image by absolute path, so dyld matches them by their original
    # install names even when Homebrew is not installed on the user's machine.
    for _ in $(seq 1 20); do
        before="$(find "$OUT" -name '*.dylib' | wc -l)"
        for lib in "$OUT"/*.dylib; do
            [ -f "$lib" ] || continue
            otool -L "$lib" | tail -n +2 | awk '{print $1}' | while read -r dep; do
                case "$dep" in
                    /usr/lib/* | /System/* | @loader_path/*) continue ;;
                esac
                resolved="$dep"
                if [[ "$dep" == @rpath/* ]]; then
                    for rp in $(otool -l "$lib" | awk '/LC_RPATH/{found=1; next} found && /path /{print $2; found=0}'); do
                        candidate="$rp/${dep#@rpath/}"
                        if [ -f "$candidate" ]; then resolved="$candidate"; break; fi
                    done
                fi
                if [ ! -f "$resolved" ]; then
                    resolved="$(grep -m1 "/$(basename "$dep")\$" "$BREW_DYLIB_INDEX" || true)"
                fi
                [ -n "$resolved" ] && [ -f "$resolved" ] || continue
                base="$(basename "$resolved")"
                [ -f "$OUT/$base" ] || cp -L "$resolved" "$OUT/$base"
            done
        done
        after="$(find "$OUT" -name '*.dylib' | wc -l)"
        [ "$before" = "$after" ] && break
    done
fi

if [ "$OS" = "windows" ]; then
    # MSYS2/MinGW links against DLLs under the toolchain prefix. Copy ldd
    # dependencies transitively (a copied DLL brings its own dependencies) and
    # skip core Windows DLLs, so the bundle is self-contained.
    for _ in $(seq 1 10); do
        before="$(find "$OUT" -name '*.dll' | wc -l)"
        for dll in "$OUT"/*.dll; do
            [ -f "$dll" ] || continue
            ldd "$dll" 2>/dev/null | while read -r line; do
                dep="$(awk '{print $3}' <<<"$line")"
                [ -n "$dep" ] || continue
                case "$dep" in
                    /c/Windows/* | /c/windows/* | *WINDOWS/system32/*) continue ;;
                esac
                if [ -f "$dep" ] && [ ! -e "$OUT/$(basename "$dep")" ]; then
                    cp -L "$dep" "$OUT/"
                fi
            done
        done
        after="$(find "$OUT" -name '*.dll' | wc -l)"
        [ "$before" = "$after" ] && break
    done
fi

echo "==> done"
ls -lh "$OUT"
echo
echo "Use it with:"
echo "  bash ./gradlew :desktopApp:run -Pferocast.nativeLibmpvDir=_work/native/$PLATFORM"
