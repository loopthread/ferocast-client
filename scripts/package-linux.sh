#!/usr/bin/env bash
# Builds the stable Linux artifacts (release-contract §8) from a Compose Desktop
# distributable (the jpackage app-image directory): a single-file AppImage and
# a binary tarball.
#
# Usage: scripts/package-linux.sh <distributable-dir> <output-dir> <version>
# Requires appimagetool on PATH or via the APPIMAGETOOL env var.
set -euo pipefail

DIST_DIR="${1:?distributable dir}"
OUT_DIR="${2:?output dir}"
VERSION="${3:?version}"

APP_NAME="ferocast-client"
LAUNCHER="io.github.loopthread.ferocastclient"
ARCH="x86_64"

if [ ! -x "$DIST_DIR/bin/$LAUNCHER" ]; then
    echo "error: launcher not found at $DIST_DIR/bin/$LAUNCHER" >&2
    exit 1
fi
APPIMAGETOOL="${APPIMAGETOOL:-$(command -v appimagetool || true)}"
if [ -z "$APPIMAGETOOL" ]; then
    echo "error: appimagetool not found (set APPIMAGETOOL)" >&2
    exit 1
fi

mkdir -p "$OUT_DIR"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

# Binary tarball: distributable contents under a top-level folder.
PKG_DIR="$WORK/$APP_NAME-linux-$ARCH"
mkdir -p "$PKG_DIR"
cp -a "$DIST_DIR/." "$PKG_DIR/"
tar -czf "$OUT_DIR/$APP_NAME-$VERSION-linux-$ARCH.tar.gz" -C "$WORK" "$APP_NAME-linux-$ARCH"

# AppImage: AppDir layout with the launcher under usr/bin so the jpackage
# launcher resolves its app home as usr/ and finds lib/ next to it.
APPDIR="$WORK/AppDir"
mkdir -p "$APPDIR/usr/bin" "$APPDIR/usr/lib"
cp -a "$DIST_DIR/bin/." "$APPDIR/usr/bin/"
cp -a "$DIST_DIR/lib/." "$APPDIR/usr/lib/"
cp "$DIST_DIR/lib/$LAUNCHER.png" "$APPDIR/$APP_NAME.png"
ln -s "$APP_NAME.png" "$APPDIR/DirIcon"
cat > "$APPDIR/AppRun" <<'EOF'
#!/bin/sh
exec "$APPDIR/usr/bin/io.github.loopthread.ferocastclient" "$@"
EOF
chmod +x "$APPDIR/AppRun"
cat > "$APPDIR/$APP_NAME.desktop" <<EOF
[Desktop Entry]
Type=Application
Name=Ferocast Client
Comment=Cross-platform client for a Ferocast media server
Exec=$LAUNCHER
Icon=$APP_NAME
Categories=AudioVideo;Video;Player;
Terminal=false
EOF

APPIMAGE_EXTRACT_AND_RUN=1 "$APPIMAGETOOL" "$APPDIR" \
    "$OUT_DIR/$APP_NAME-$VERSION-linux-$ARCH.AppImage" >/dev/null

ls -la "$OUT_DIR"
