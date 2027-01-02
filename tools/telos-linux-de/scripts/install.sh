#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
ROOT_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
WITH_WAYDROID=0
WITH_ATL=0
RT_SOURCE="distro"

for arg in "$@"; do
  case "$arg" in
    --with-waydroid) WITH_WAYDROID=1 ;;
    --with-atl) WITH_ATL=1 ;;
    --builtin) RT_SOURCE="builtin" ;;
    --distro) RT_SOURCE="distro" ;;
  esac
done

echo "[Telos Linux DE] Installing session files & Windows 11 Dark Fluent theme for GDM / SDDM / LightDM..."
sudo install -d \
  /usr/local/bin \
  /usr/share/telos-desktop/scripts \
  /usr/share/telos-desktop/session/labwc \
  /usr/share/telos-desktop/session/waybar \
  /usr/share/telos-desktop/session/mako \
  /usr/share/telos-desktop/session/fuzzel \
  /usr/share/themes/TelosWin11Dark/openbox-3 \
  /usr/share/wayland-sessions \
  /usr/share/xsessions \
  /usr/share/icons/hicolor/256x256/apps

if [ -f "${ROOT_DIR}/bin/telos-desktop" ]; then
  sudo install -m 755 "${ROOT_DIR}/bin/telos-desktop" /usr/local/bin/telos-desktop
elif [ -f "${ROOT_DIR}/build/install/telos-linux-de/bin/telos-linux-de" ]; then
  sudo install -d /opt/telos-linux-de
  sudo cp -R "${ROOT_DIR}/build/install/telos-linux-de/." /opt/telos-linux-de/
  printf '#!/usr/bin/env bash\nexec /opt/telos-linux-de/bin/telos-linux-de "$@"\n' | sudo tee /usr/local/bin/telos-desktop >/dev/null
  sudo chmod 755 /usr/local/bin/telos-desktop
fi

sudo install -m 755 "${ROOT_DIR}/session/telos-session" /usr/local/bin/telos-session
sudo install -m 755 "${ROOT_DIR}/session/labwc-autostart" /usr/share/telos-desktop/session/labwc-autostart
if [ -f "${ROOT_DIR}/scripts/telos-ultra-ctl" ]; then
  sudo install -m 755 "${ROOT_DIR}/scripts/telos-ultra-ctl" /usr/local/bin/telos-ultra-ctl
fi
sudo install -m 644 "${ROOT_DIR}/session/telos-wayland.desktop" /usr/share/wayland-sessions/telos.desktop
sudo install -m 644 "${ROOT_DIR}/session/telos-x11.desktop" /usr/share/xsessions/telos.desktop
sudo install -m 755 "${ROOT_DIR}/scripts/install-android-runtime.sh" /usr/share/telos-desktop/scripts/install-android-runtime.sh

# Install Windows 11 Dark Fluent labwc window manager theme & configs
if [ -d "${ROOT_DIR}/session/labwc/theme/openbox-3" ]; then
  sudo install -m 644 "${ROOT_DIR}/session/labwc/theme/openbox-3/"* /usr/share/themes/TelosWin11Dark/openbox-3/
fi
if [ -f "${ROOT_DIR}/session/labwc/rc.xml" ]; then
  sudo install -m 644 "${ROOT_DIR}/session/labwc/rc.xml" /usr/share/telos-desktop/session/labwc/rc.xml
fi
if [ -f "${ROOT_DIR}/session/labwc/menu.xml" ]; then
  sudo install -m 644 "${ROOT_DIR}/session/labwc/menu.xml" /usr/share/telos-desktop/session/labwc/menu.xml
fi
if [ -f "${ROOT_DIR}/session/waybar/config.jsonc" ]; then
  sudo install -m 644 "${ROOT_DIR}/session/waybar/config.jsonc" /usr/share/telos-desktop/session/waybar/config.jsonc
fi
if [ -f "${ROOT_DIR}/session/waybar/style.css" ]; then
  sudo install -m 644 "${ROOT_DIR}/session/waybar/style.css" /usr/share/telos-desktop/session/waybar/style.css
fi
if [ -f "${ROOT_DIR}/session/mako/config" ]; then
  sudo install -m 644 "${ROOT_DIR}/session/mako/config" /usr/share/telos-desktop/session/mako/config
fi
if [ -f "${ROOT_DIR}/session/fuzzel/fuzzel.ini" ]; then
  sudo install -m 644 "${ROOT_DIR}/session/fuzzel/fuzzel.ini" /usr/share/telos-desktop/session/fuzzel/fuzzel.ini
fi

if [ -f "${ROOT_DIR}/telos.png" ]; then
  sudo install -m 644 "${ROOT_DIR}/telos.png" /usr/share/icons/hicolor/256x256/apps/telos.png
fi

if [ "${WITH_WAYDROID}" -eq 1 ]; then
  sudo bash "${ROOT_DIR}/scripts/install-android-runtime.sh" waydroid "${RT_SOURCE}"
fi
if [ "${WITH_ATL}" -eq 1 ]; then
  sudo bash "${ROOT_DIR}/scripts/install-android-runtime.sh" atl "${RT_SOURCE}"
fi

echo "[Telos Linux DE] Installed Ultra Edition (labwc + Floating Glass Waybar Dock + mako + telos-ultra-ctl)."
echo "[Telos Linux DE] Log out and choose 'Telos Desktop (Wayland)' or 'Telos Desktop (X11)' from GDM/SDDM/LightDM."
echo "[Telos Linux DE] Recommended packages: labwc waybar mako swaybg swayidle swaylock grim slurp wl-clipboard cliphist kanshi wlsunset fuzzel wf-recorder playerctl power-profiles-daemon xdg-desktop-portal-wlr wireplumber"
