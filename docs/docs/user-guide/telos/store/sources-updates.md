# Sources, updates and installing

Where the Store gets apps from, which addresses it understands, the per-app options, how update checks and
notifications work, how an APK is installed or removed, and how to move your list to or from Obtainium. For the screens
see the [Store overview](./).

## Sources

Paste any of these addresses into **Add app** and Telos recognizes the source.

| Source | Address that is recognized | How it is checked |
| --- | --- | --- |
| GitHub | `github.com/owner/repo` | Releases of the repository: the newest 15 are read, drafts are skipped, pre-releases only when enabled. The first release that has a matching APK wins |
| GitLab | `gitlab.com/...`, or a host starting with `gitlab.` | The releases API. Sub groups in the path are kept |
| Codeberg, Forgejo, Gitea | `codeberg.org/owner/repo`, `gitea.com`, hosts starting with `gitea.`, `forgejo.` or `git.` with a two-part path | The Gitea releases API of any compatible server |
| F-Droid | `f-droid.org/packages/<package>` | The per-app version list of f-droid.org |
| IzzyOnDroid | `apt.izzysoft.de/...` with the package name | The same, from the IzzyOnDroid repository |
| SourceForge | `sourceforge.net/projects/<name>` | The newest `.apk` in the project's files |
| Any web page | Any other `http(s)` address | The page is searched for links to `.apk` files, or for links that match a link filter. The link with the highest version wins |
| Direct APK link | An address that ends in `.apk` | A fixed download. There is no version check, so it never reports updates |

Notes:

- The APK that fits the phone's CPU is chosen: the one that names your architecture first, then universal ones, and
  other CPU types last. If the newest release has no APK for the phone, older releases are looked at.
- The update engine can read any F-Droid repository through its `index-v1.json`, but the Add dialog only creates
  F-Droid sources for `f-droid.org` and IzzyOnDroid addresses.
- Only `http` and `https` addresses work.
- An address that is already in your list is refused with "This app is already in your list".
- The name is guessed from the address and can be changed under **Rename**.

### Obtainium sources that are not supported

When you import an Obtainium file, entries from APKMirror, Uptodown, Aptoide, APKPure, the Play Store, Huawei,
Tencent, RuStore and Telegram are counted as unsupported and skipped.

## Per-app settings

Open an app in the Store to change how it is tracked.

| Setting | Default | Effect |
| --- | --- | --- |
| Track only | off | Tells you about new versions, never downloads or installs them. **Update all** skips it |
| Stay on this version | off | No update is offered. The row shows "pinned" |
| Skip this version | none | Ignores exactly one release. The next release is offered again. Undo with **Stop skipping** |
| Check for updates | on | Turn off to skip both background and manual update checks for this app |
| Exclude from background updates | off | The app is only checked and updated when you ask |
| File name filter | empty | A regular expression that picks the right APK from the release, for example `arm64` or `universal`. Empty means the best match for this phone |
| Include pre-releases | off | Pre-releases are considered (GitHub, GitLab and Gitea sources) |
| Category | empty | A label for grouping. Categories are available inside the Filters dialog |
| Note | empty | A free text note |
| Rename | | Changes the name in the list |

After changing the filter or pre-releases choose **Apply and check** to look at the source again at once. A filter that
does not parse as a regular expression is ignored.

## Updates

| Option | Default | Where | Effect |
| --- | --- | --- | --- |
| Check for updates | 6 hours | Store settings | Never, 1 h, 3 h, 6 h, 12 h, Daily |
| Only on Wi-Fi | on | Store settings | The check runs only on an unmetered connection |
| Notify about updates | on | Store settings | A notification for new versions |
| Install updates automatically | on | Store settings | Installs eligible non-Play updates without asking, only when Shizuku or root allows it. Telos itself is notification-only |
| Update multiple apps in parallel | on | Store settings | Downloads and installs up to three apps at once. Telos Launcher is always updated last |
| GitHub token (optional) | empty | Store settings | Raises GitHub's limit from 60 to 5000 requests per hour |

### How the background check works

- It is a periodic background job of Android (not a permanent service). The interval you choose is the repeat time, and
  Android decides the exact moment. "Never" cancels the job.
- Apps with **Check for updates** off are skipped in every check. **Exclude from background updates** skips only background checks, and apps that are only a Play Store listing are not checked by Telos.
- An app has an update when the release has a higher version code than the installed one, or, when the source gives no
  version code, when the version numbers in the version names are higher (so `v1.4.2` against `1.4.2` works).
- Pinned apps and a skipped version are not reported.
- After a run, the time of the last check is saved.
- If five or more sources fail and nothing else happened, the job is retried later. A few unreachable sources next to
  working ones do not cause a retry.

### Telos updates itself

The signed release build of Telos is in the Store list from the first start, with the project's GitHub releases as its source. It is checked together with the other apps (every 6 hours by default, see the table above) and you get a notification when a new version is out; Telos is never installed automatically. In a manual **Update all**, Telos is installed only after the other app updates finish. The release asset picker ranks APK filenames against Android's supported ABIs (`telos-arm64-v8a.apk`, `telos-armeabi-v7a.apk` or `telos-x86_64.apk`). F-Droid builds use their own update channel. Debug and nightly builds may see the GitHub listing, but their different package IDs mean a stable APK is not an in-place update for them. Use the appropriate build channel. You can stop checking it with **Check for updates** on the Telos entry.

### Notifications

A notification on the channel "App updates" (with the icon of the app) says "Update for (app)" or "N app updates", or, after silent installs, "(app)
was updated". It only announces versions you have not been told about yet, so you do not get the same message every six
hours. Tapping it opens the Store. Notifications are not counted as announced when they are switched off.

### Manual checks

- **Check for updates** on the dashboard checks everything. The message says "N update(s) available", "Up to date, N
  source(s) could not be reached" or "Everything is up to date".
- **Check now** on an app page checks that app.
- **Update all** installs every available update except Track only apps. Telos Launcher is always last; with the default parallel setting, up to three other apps download/install at once and Telos waits for their installer results.

## Install and uninstall

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:028bf778f831643317ba882b522727727f8beceb76ebc44e2d6995043a3e9b72 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:f53297e27b332f17276ddb3fba340d17c757d6686f2e1735f04fe1318c59aebe -->

The APK is streamed directly to private app storage and then installed. The list and app page show progress and speed, with Pause/Resume. A network interruption is retried automatically. Partial files remain after a cancelled task or process restart: request the same release again to resume it, including files started before this update. Separate tracked entries download independently even when they share a URL. <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:70d3fc9474c4783af1ce89307dd94df6f40204236fb7d8c7965af1c312626d54 -->

HTTP Range and a server validator protect resumption; if the server reports an inconsistent range or a changed validator, the download restarts.

<!-- /coderabbit-ai-generated:v1 --> Completed APK downloads are cleaned up after validation or installation, including failures. APKs are not loaded as a single byte array in memory.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

| Backend | Behavior |
| --- | --- |
| Shizuku | Silent install through `pm install` in Shizuku's shell |
| Root | Silent install through the superuser |
| System installer | Always available. Android asks you to confirm each install |

Telos tries them in this order. If a silent backend is available but fails, Telos reports the error and does **not**
fall through to the prompt, so you are not surprised by a second install dialog.

- **Safety check:** the downloaded file is checked with Android before installing. If it is for another package than the
  tracked app, it is deleted and you see "This file is for X, not for Y". For an app added by address, the package name
  is learned from the first download.
- Android itself refuses an update signed with a different key than the installed app.
- **Uninstall app** on the app page asks Android to remove the package, and Android shows its own confirmation.
- **Remove from list** only removes the entry from the Store. The installed app stays on the phone.

### Silent updates

Silent installs happen in two cases: you install from the Store while Shizuku or root is allowed, or the background
check runs with automatic updates enabled globally or for that app. An explicit per-app choice overrides the global option. Updates of apps set to Track only are never installed.

## Discovery and update consent

Opening the Store starts an update check. Update checks also discover non-system apps installed outside Google Play (including installs with no known installer), using a known recommended source, F-Droid, then IzzyOnDroid. Unsupported apps are left alone. Discovery of a package is retried at most once per day. These apps appear in the normal list and Updates filter when a newer version exists; automatic updates start **off**, even if the global option is on.

Choosing **Update** or **Update all** offers **Enable and update** or **Update this time only** when any selected app has automatic updates off. Enable applies only to the selected apps. You can switch it off again in each app’s settings. Android still requires a compatible package and signing key. Without Shizuku/root silent-install permission, automatic updates remain notifications rather than silently installing.

The **Filters** button contains app status and category choices in a scrollable dialog, so they fit on narrow screens.

### Ελληνικά

Το Store εντοπίζει υποστηριζόμενες εφαρμογές από άλλα stores, εκτός του Google Play, και εμφανίζει διαθέσιμες αναβαθμίσεις. Η αυτόματη αναβάθμιση παραμένει αρχικά κλειστή για τις εφαρμογές που εντοπίστηκαν. Στην «Ενημέρωση» ή «Ενημέρωση όλων» μπορείς να επιλέξεις «Ενεργοποίηση και ενημέρωση» για τις επιλεγμένες εφαρμογές ή «Ενημέρωση μόνο τώρα». Η αυτόματη εγκατάσταση χωρίς επιβεβαίωση απαιτεί κατάλληλη άδεια Shizuku ή root.

Οι λήψεις δείχνουν ταχύτητα και πρόοδο, με «Παύση» και «Συνέχιση». Μετά από διακοπή δικτύου επαναλαμβάνονται αυτόματα. Η συνέχιση από το ίδιο σημείο εξαρτάται από την υποστήριξη του server· διαφορετικά η λήψη ξεκινά ξανά με ασφάλεια. Τα «Φίλτρα» ανοίγουν σε παράθυρο που χωρά και σε μικρές οθόνες.

## Add installed apps

**More > Add installed apps** lists the apps on the phone. Select some and tap **Add (N)**. For each one Telos looks for
a source, F-Droid first and then IzzyOnDroid, and adds the ones it finds. Apps found nowhere are not added.

## Import and export

Import and export use the **Obtainium export file format**, in both directions, so you can move your list from
Obtainium to Telos and back.

| Action | Where | Result |
| --- | --- | --- |
| Export | More > Export (Obtainium file) | A JSON file `telos-store-export.json` with an `apps` list. Each app has its id, address, name, versions, additional settings (track only, exempt from background updates, pre-releases and the file name filter), pinned and category |
| Import | More > Import (Obtainium file) | Adds every app whose address Telos understands. A summary tells how many were added, skipped (already in the list) and unsupported |
| Share one app | App page > Share link | An `obtainium://add/<address>` link |
| Open a link | | `obtainium://add/<address>` fills the Add dialog, `obtainium://app/<definition>` adds the app, with the message "App added", "Already in your list" or "This app is not supported" |

Only the first category of an app is kept on import. Installed state is taken from the phone, not from the file.

## Privacy and permissions

- Requests go only to the sources of the apps you track, and to GitHub with your token when you set one (stored encrypted with an Android Keystore key; a token saved by an older version is encrypted automatically).
- The list, options and cache stay on the phone. Per-app and global options are in private preferences, not in the
  database.

## Limitations

- No split APKs or bundles, and no sources that need a login.
- Direct APK links have no version check.
- One category per app on export.
- Update detection depends on version names for sources without version codes. Unusual names may be compared wrongly.
- Android may delay the background job, especially on strict battery settings.

## Troubleshooting

| Problem | Try this |
| --- | --- |
| "Could not reach the source of (app)" | Check your network and the source address. Open the address in a browser |
| "No release found" | The repository has no APK in its releases, or the file name filter excludes them |
| Wrong APK is picked | Set a **File name filter**, for example `arm64` or `universal` |
| "This is not a web address" | Enter a full `http(s)` address |
| "GitHub's request limit is reached" | Add a token in Store settings |
| Update is not installed in the background | Turn on **Install updates automatically** and make Shizuku or root available, otherwise only a notification is shown |
| The installer does not open | Allow "Install unknown apps" for Telos in Android settings |
| Imported apps show as not installed | Their package ids differ from the installed ones. Edit the package name or add the app again |


## Εισαγωγή από Obtainium

Από το μενού του Store επιλέξτε εισαγωγή αρχείου Obtainium και ανοίξτε το JSON που εξάγατε. Εισάγονται οι εφαρμογές από το πεδίο `apps`, μεμονωμένες διαμορφώσεις ή λίστες JSON, μαζί με τις υποστηριζόμενες επιλογές πηγής (φίλτρο APK, prereleases), κατηγορία, καρφίτσωμα και παρακολούθηση χωρίς εγκατάσταση. Οι γενικές ρυθμίσεις εμφάνισης και τα credentials του Obtainium δεν μεταφέρονται. Πηγές που δεν υποστηρίζει το Telos αναφέρονται στην περίληψη εισαγωγής.

Υποστηρίζονται τα links `obtainium://app/<encoded JSON>`, `obtainium://apps/<encoded array>`, `obtainium://add/<url>` και `obtainium://add?url=<encoded url>`. Η προσθήκη δεν εγκαθιστά αυτόματα εφαρμογές. Η αυτόματη αναβάθμιση παραμένει απενεργοποιημένη για εισαγόμενες εφαρμογές.

### Obtainium import

Use the Store menu to import an Obtainium JSON export, a single app configuration or an array of configurations. Supported source options, category, pinning and track-only settings are retained. Global Obtainium preferences and credentials are not imported. Unsupported sources are reported in the import summary. App and bulk-app links import configurations; add links prefill the source form. Import does not install apps or enable automatic updates.


Automatic updates are enabled for new Store configurations and newly discovered
non-Play apps follow that setting. Turn off automatic installation in Store
settings to stop all automatic installs, or disable it for individual apps.

When Shizuku or root is authorized, Store uses that installer even if the preference is still
**Session**. Updates then skip the extra confirmation dialog. Frozen, disabled or standby apps
are updated in place (`pm install -r --skip-enable`) and stay frozen. Session remains the
fallback and still thaws first, because the unprivileged installer cannot write a disabled package.
Existing saved settings are preserved. Play-managed installs are excluded from
automatic installation even if a separate source is tracked. Wi-Fi, battery and
background check settings still apply. Android confirmation is required with the
session installer; silent updates need an available privileged installer.
Launcher self-updates are deferred while an alarm is scheduled; other apps can
still update.
