#!/usr/bin/env bash
set -euo pipefail

# Usage: install-android-runtime.sh <waydroid|atl> <distro|builtin>
RUNTIME="${1:-}"
SOURCE="${2:-distro}"

if [ "${RUNTIME}" != "waydroid" ] && [ "${RUNTIME}" != "atl" ]; then
  echo "Usage: $0 <waydroid|atl> <distro|builtin>" >&2
  exit 1
fi

if [ "${SOURCE}" != "distro" ] && [ "${SOURCE}" != "builtin" ]; then
  echo "Invalid install source: ${SOURCE} (expected distro or builtin)" >&2
  exit 1
fi

detect_pm() {
  if command -v apt-get >/dev/null 2>&1; then echo "apt"
  elif command -v dnf >/dev/null 2>&1; then echo "dnf"
  elif command -v pacman >/dev/null 2>&1; then echo "pacman"
  elif command -v zypper >/dev/null 2>&1; then echo "zypper"
  else echo "unknown"
  fi
}

PM="$(detect_pm)"
echo "[Telos] Installing ${RUNTIME} via ${SOURCE} (detected package manager: ${PM})..."

if [ "${RUNTIME}" = "waydroid" ]; then
  if [ "${SOURCE}" = "distro" ]; then
    case "${PM}" in
      apt) apt-get update && apt-get install -y waydroid ;;
      dnf) dnf install -y waydroid ;;
      pacman) pacman -Sy --noconfirm waydroid ;;
      zypper) zypper install -y waydroid ;;
      *) echo "Unsupported package manager. Use 'builtin' installer." >&2; exit 2 ;;
    esac
  else
    # Built-in official Waydroid repository setup
    case "${PM}" in
      apt)
        apt-get update && apt-get install -y curl ca-certificates
        curl -s https://repo.waydro.id | bash
        apt-get install -y waydroid
        ;;
      dnf)
        dnf install -y waydroid
        ;;
      pacman)
        pacman -Sy --noconfirm waydroid
        ;;
      *)
        echo "Falling back to Waydroid container initialization guidance for ${PM}." >&2
        exit 2
        ;;
    esac
  fi
  echo "[Telos] Waydroid installed. Initializing system image..."
  waydroid init || true
  systemctl enable --now waydroid-container || true
  exit 0
fi

if [ "${RUNTIME}" = "atl" ]; then
  if [ "${SOURCE}" = "distro" ]; then
    case "${PM}" in
      pacman) pacman -Sy --noconfirm android-translation-layer || true ;;
      dnf) dnf install -y android-translation-layer || true ;;
      apt) apt-get update && apt-get install -y android-translation-layer || echo "ATL not yet in your distro apt repo — use 'Built-in Installer'." ;;
      zypper) zypper install -y android-translation-layer || true ;;
      *) echo "Unsupported package manager. Use 'builtin' installer." >&2; exit 2 ;;
    esac
  else
    # Built-in lightweight ATL build/install via meson + ninja (experimental)
    echo "[Telos] Built-in ATL setup checks dependencies and builds android_translation_layer..."
    case "${PM}" in
      apt) apt-get update && apt-get install -y git meson ninja-build build-essential pkg-config libgtk-4-dev ;;
      dnf) dnf install -y git meson ninja-build gcc pkgconf-pkg-config gtk4-devel ;;
      pacman) pacman -Sy --noconfirm git meson ninja base-devel gtk4 ;;
      *) echo "Install meson/ninja/gtk4 manually for ${PM}." >&2; exit 2 ;;
    esac
    WORK="/opt/telos-atl-src"
    rm -rf "${WORK}"
    git clone --depth 1 https://gitlab.com/android_translation_layer/android_translation_layer.git "${WORK}"
    meson setup "${WORK}/build" "${WORK}"
    ninja -C "${WORK}/build"
    ninja -C "${WORK}/build" install
  fi
  exit 0
fi
