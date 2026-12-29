# Update problems

An Android installation can fail for several reasons. **Do not uninstall Telos just because Android reports "App not installed."** Uninstalling removes app data that a backup may not contain.

## Check the downloaded APK

- Download a fresh copy from [GitHub Releases](https://github.com/koukomin/Telos-Launcher/releases). Stable Telos Android builds are signed with the repository's release key.
- Choose `telos-arm64-v8a.apk` for most modern phones, or `telos-armeabi-v7a.apk` for a 32-bit ARM device. The VM's x86_64 APK is not a phone update for ARM phones.
- Install an APK, not its `.idsig` sidecar, a ZIP artifact or a desktop executable. Make sure Android permits installation from the browser or file manager and there is sufficient storage.
- Check whether Android reports a signing mismatch, a version downgrade, incompatibility, corruption, or another error.

## Stable, debug and nightly builds

The stable release has package ID `com.dimitris.telos.release`. A development build uses `com.dimitris.telos.debug` and a debug signing key; nightly uses `com.dimitris.telos.nightly`. These are separate apps. A debug artifact is not a direct update to the stable app. Android requires the same installed package ID and signing identity for an update, and may reject an older version code.

If you have ADB available, you can get the exact Android installer error with `adb install -r path/to/telos.apk` using the correct, downloaded APK. This requests an in-place update rather than deleting the app. Do not add a downgrade flag or uninstall until you understand the failure.

## Back up before changing builds

If you must change to a build with a different signature or package ID:

1. Create a regular launcher backup and, where appropriate, a [Telos Full Snapshot](../telos/launcher/full-snapshot). Choose the components you need and save the archive outside app-private storage.
2. Keep any encryption passphrase and verify that the archive can be opened. Cloud logins, account passwords, device-bound keys and connection credentials are not included. Other app data may also be excluded.
3. Prefer installing the other variant alongside the existing app when its package ID differs. Only uninstall an existing build if a verified backup and the specific migration procedure make it necessary.
4. Restore the applicable backup in Telos and reconnect accounts. If a format or schema is incompatible, keep the old build/data until you can export a compatible backup.

See [Telos Store](../telos/store/) for the same Android signing and update constraints on installed applications.
