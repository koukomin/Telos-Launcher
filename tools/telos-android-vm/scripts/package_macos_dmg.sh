#!/usr/bin/env bash
set -euo pipefail

# Usage: package_macos_dmg.sh <stage_dir> <out_dmg> <version> <arch>
STAGE_DIR="$1"
OUT_DMG="$2"
VERSION="$3"
ARCH="$4"

APP_NAME="Telos Android VM.app"
BUILD_ROOT="$(mktemp -d)"
APP_DIR="${BUILD_ROOT}/${APP_NAME}"
mkdir -p "${APP_DIR}/Contents/MacOS" "${APP_DIR}/Contents/Resources"

cp -R "${STAGE_DIR}/." "${APP_DIR}/Contents/MacOS/"
chmod +x "${APP_DIR}/Contents/MacOS/TelosAndroidVm"

if [ -f "${STAGE_DIR}/telos.icns" ]; then
  cp "${STAGE_DIR}/telos.icns" "${APP_DIR}/Contents/Resources/telos.icns"
fi

cat > "${APP_DIR}/Contents/Info.plist" <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>CFBundleName</key>
  <string>Telos Android VM</string>
  <key>CFBundleDisplayName</key>
  <string>Telos Android VM (${ARCH})</string>
  <key>CFBundleIdentifier</key>
  <string>com.dimitris.telos.androidvm</string>
  <key>CFBundleVersion</key>
  <string>${VERSION}</string>
  <key>CFBundleShortVersionString</key>
  <string>${VERSION}</string>
  <key>CFBundleExecutable</key>
  <string>TelosAndroidVm</string>
  <key>CFBundleIconFile</key>
  <string>telos.icns</string>
  <key>CFBundlePackageType</key>
  <string>APPL</string>
  <key>NSHighResolutionCapable</key>
  <true/>
</dict>
</plist>
EOF

# Ad-hoc sign so Apple Silicon executes cleanly without manual binary tweaks
codesign --force --deep --sign - "${APP_DIR}" || true

mkdir -p "$(dirname "${OUT_DMG}")"
ln -s /Applications "${BUILD_ROOT}/Applications"
hdiutil create -volname "Telos Android VM (${ARCH})" -srcfolder "${BUILD_ROOT}" -ov -format UDZO "${OUT_DMG}"
rm -rf "${BUILD_ROOT}"
echo "Created ${OUT_DMG}"
