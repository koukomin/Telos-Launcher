# Safe Mode and Quick Settings

Telos enters Safe Mode when two consecutive crashes occur in the first 15 seconds
of their respective processes and within 30 seconds of each other. Safe Mode
pauses video wallpaper playback, bypasses custom Home widgets and gestures, and
defers optional startup work. Use the banner to open the App Drawer or Settings,
copy the most recent startup crash report, or restore your normal Home. Your
widgets, wallpaper, and gestures are preserved when you exit.

To add a tile, open Android Quick Settings, tap **Edit**, and drag the tile into
your active tiles. Android asks you to unlock the device before acting on a tile
from the lock screen.

- **Telos Freeze Now** counts thawed Auto Freeze candidates and apps Telos owns
  for the current Android user. Tapping freezes eligible background apps using
  the configured backend. It skips the foreground app and waits for Usage Access
  if Telos cannot identify it. Island may need a second tap on its notification.
- **Telos Tor** shows Tor connection status and controls Tor through Telos
  Network. If Android still needs VPN consent or Telos Network is protected by
  App Lock, finish the action in Telos Network. Existing Tor routing rules remain
  in place.
- **Privacy Shield** opens the Privacy Shield tab of Telos System.

## Context Profiles

In Launcher Settings → Context Profiles, a profile can temporarily select a
Smart Freeze preset, change Tor, Telos Network VPN, or Android Private DNS, and
run a Smart Freeze candidate sweep on entry or exit. Leave the package list empty to sweep all candidates, or specify the packages to include. The sweep honors Smart
Freeze exclusions and maintenance holds. It does not thaw apps when the profile
ends. VPN activation needs prior Android consent, and Private DNS changes need
authorized Shizuku access. When the active profile changes, Telos restores the
network settings it still controls within the launcher session.
