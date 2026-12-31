#!/usr/bin/env bash
# Packaging contract test: use a stub appimagetool, not a native AppImage build.
set -euo pipefail
SCRIPT="$(cd "$(dirname "$0")" && pwd)/package_linux_appimage.sh"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
mkdir -p "$TMP/stage" "$TMP/bin" "$TMP/out"
printf '#!/usr/bin/env bash\nexit 0\n' > "$TMP/stage/TelosAndroidVm"
printf 'test icon\n' > "$TMP/stage/telos.png"
cat > "$TMP/bin/appimagetool" <<'STUB'
#!/usr/bin/env bash
set -euo pipefail
test -x "$1/AppRun"
test -x "$1/usr/bin/TelosAndroidVm"
test "${ARCH:?}" = "${EXPECTED_ARCH:?}"
test "${FAIL_TOOL:-0}" = 0
printf 'fixture %s\n' "$ARCH" > "$2"
STUB
chmod +x "$TMP/bin/appimagetool"
export PATH="$TMP/bin:$PATH"
for arch in x64 arm64; do
  case "$arch" in
    x64) export EXPECTED_ARCH=x86_64 ;;
    arm64) export EXPECTED_ARCH=aarch64 ;;
  esac
  bash "$SCRIPT" "$TMP/stage" "$TMP/out" "0.0.1" "$arch"
  test -s "$TMP/out/telos-android-vm-linux-$arch-0.0.1-portable.tar.gz"
  tar -tzf "$TMP/out/telos-android-vm-linux-$arch-0.0.1-portable.tar.gz" | grep -Fx './portable.flag'
  grep -Fx "fixture $EXPECTED_ARCH" "$TMP/out/telos-android-vm-linux-$arch-0.0.1.AppImage"
done
if FAIL_TOOL=1 EXPECTED_ARCH=aarch64 bash "$SCRIPT" "$TMP/stage" "$TMP/out" "0.0.2" arm64; then
  echo "AppImage packaging must report tool failure" >&2
  exit 1
fi
echo "Linux packaging contract passed (x64 and arm64; tool failure propagates)"
