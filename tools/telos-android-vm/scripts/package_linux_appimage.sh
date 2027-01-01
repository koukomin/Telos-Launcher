#!/usr/bin/env bash
set -euo pipefail

# Usage: package_linux_appimage.sh <stage_dir> <out_dir> <version> <arch>
STAGE_DIR="$1"
OUT_DIR="$2"
VERSION="$3"
ARCH="$4"

mkdir -p "${OUT_DIR}"

# 1. Portable tar.gz (includes portable.flag)
TAR_STAGE="$(mktemp -d)"
cp -R "${STAGE_DIR}/." "${TAR_STAGE}/"
chmod +x "${TAR_STAGE}/TelosAndroidVm"
echo "portable" > "${TAR_STAGE}/portable.flag"
tar -C "${TAR_STAGE}" -czf "${OUT_DIR}/telos-android-vm-linux-${ARCH}-${VERSION}-portable.tar.gz" .
rm -rf "${TAR_STAGE}"

# 2. AppDir + AppImage (required for release packaging)
APPDIR="$(mktemp -d)/TelosAndroidVm.AppDir"
mkdir -p "${APPDIR}/usr/bin" "${APPDIR}/usr/share/applications" "${APPDIR}/usr/share/icons/hicolor/256x256/apps"
cp -R "${STAGE_DIR}/." "${APPDIR}/usr/bin/"
chmod +x "${APPDIR}/usr/bin/TelosAndroidVm"

if [ -f "${STAGE_DIR}/telos.png" ]; then
  cp "${STAGE_DIR}/telos.png" "${APPDIR}/telos.png"
  cp "${STAGE_DIR}/telos.png" "${APPDIR}/usr/share/icons/hicolor/256x256/apps/telos.png"
fi

cat > "${APPDIR}/telos-android-vm.desktop" <<EOF
[Desktop Entry]
Type=Application
Name=Telos Android VM
Comment=Encrypted Android VM powered by Telos (${ARCH})
Exec=TelosAndroidVm
Icon=telos
Terminal=false
Categories=System;Emulator;
EOF
cp "${APPDIR}/telos-android-vm.desktop" "${APPDIR}/usr/share/applications/"

cat > "${APPDIR}/AppRun" <<'EOF'
#!/usr/bin/env bash
HERE="$(dirname "$(readlink -f "$0")")"
exec "${HERE}/usr/bin/TelosAndroidVm" "$@"
EOF
chmod +x "${APPDIR}/AppRun"

case "${ARCH}" in
  x64) APPIMAGE_ARCH=x86_64 ;;
  arm64) APPIMAGE_ARCH=aarch64 ;;
  *) echo "Unsupported Linux AppImage architecture: ${ARCH}" >&2; exit 1 ;;
esac
ARCH="${APPIMAGE_ARCH}" appimagetool "${APPDIR}" "${OUT_DIR}/telos-android-vm-linux-${ARCH}-${VERSION}.AppImage"
test -s "${OUT_DIR}/telos-android-vm-linux-${ARCH}-${VERSION}.AppImage"

rm -rf "$(dirname "${APPDIR}")"
echo "Linux packages written to ${OUT_DIR}"
