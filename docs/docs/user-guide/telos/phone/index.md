# Telos Phone

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:b7349a807775d3ac0e23562e4a99fd789ddd1d1e98511c1b3ba6a0ac912f3cba -->

Telos Phone is the built-in dialer, with recents, contacts, favorites, call recording and call screening.
Its navigation takes cues from [Google Phone](https://play.google.com/store/apps/details?id=com.google.android.dialer)
and uses the Telos theme. The dialer builds on *Right Dialer*, with privacy and power-user ideas from
*Secure Dialer* and *Ever Dialer* (see the [credits](https://github.com/koukomin/Telos-Launcher#projects-telos-is-based-on)).

<!-- /coderabbit-ai-generated:v1 -->

Phone is a [virtual app](../#how-the-built-in-apps-work): it is part of the launcher, not a separate APK.
Text messages are in the same app, see [Messages](../messages/).

::: info This section
This is the feature reference of Telos Phone. It is split into pages:

- [Calls](./calls) for the keypad, T9 search, network codes, the in-call screen, gestures and dual SIM
- [Contacts](./contacts) for the contact list, the contact page, groups, duplicates and vCards
- [Recents and recording](./recents-recording) for the call log and call recording
- [Privacy and screening](./privacy-screening) for blocking, hidden contacts, app lock and backups
- [SIP and FRITZ!Box](./sip-fritzbox) for VoIP calls and the remote phonebook
:::

## How to open it

| From | What happens |
| --- | --- |
| The Telos Phone icon in the app grid or search | Opens the Recents tab |
| A `tel:` link or a "dial" request from another app | Opens the keypad with the number filled in, nothing is dialed |
| An `ACTION_CALL` request for a `tel:` number | Opens the keypad with the number filled in. You press the call button yourself, so no other app can start a call for you |
| The Recents or Direct call home screen widget | Opens Recents or the keypad |
| The overflow menu of a Messages screen | Switches between Phone and [Messages](../messages/) |

## A tour of the screens

### Dialer screen (the main screen)

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:fbab0662f0d082e4749aabe51ad06f985b295776f45be41555397525d9362566 -->

- One rounded search field filters the current list. Its menu opens the drawer for settings, recordings and the other Phone tools. In Recents, the filter icon shows or hides the call filters.
- The bottom bar switches between **Recents**, **Keypad**, **Contacts** and the optional **Messages** tab. If Messages is turned off in [Telos Store](../store/), its tab is hidden. Touch and hold **Messages** to hide it; touch and hold **Recents** to show it again. When another app is the default SMS app and you have not chosen yet, the Messages tab is hidden.
- Android Back follows the tabs you visited.

<!-- /coderabbit-ai-generated:v1 -->
- On phones the keypad stays in portrait. **Phone settings > Allow dialer rotation** lets it follow landscape. Tablets always rotate. Other Telos apps follow the device orientation and reflow for landscape and large fonts.

### Keypad

Digits, a live T9 result list, a green call button (or one button per SIM on dual SIM phones), a SIP button
when a SIP account is ready, and a backspace key. Details are on [Calls](./calls#the-keypad).

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:1c69b42d54896623c4aaec569c473bd96f1877232be1bb9efe5510732d645a86 -->

### Recents, Contacts, Favorites

Open the Recents filters to choose **Compact** or **Comfort** spacing and pin export or the missed-call filter. The Contacts list has its own spacing and pinned actions.

<!-- /coderabbit-ai-generated:v1 -->

Recents is the call log; Contacts and Favorites share one list screen, Favorites showing only starred
contacts. See [Recents and recording](./recents-recording) and [Contacts](./contacts).

### Contact page

Opens when you tap a contact photo, a recent's photo or the **Details** action. Call, message and chat
buttons, every number of the contact, notes, call history and the privacy toggles. See
[Contacts](./contacts#the-contact-page).

### Call screens

The system call screen (`CallActivity`) for SIM calls, a separate SIP call screen, the fake call screen, a
missed-call popup and a floating note window. See [Calls](./calls#the-in-call-screen).

### Phone settings

Reached from the three-dot menu. All settings tables in this section name the caption they live under, for
example "Calling" or "Privacy". The settings screen uses rounded cards with accent colored section captions.

## Permissions

Android asks when a feature needs a permission. These are declared by the app:

| Needed for | Permission or access | Notes |
| --- | --- | --- |
| Placing and answering calls | Phone (`CALL_PHONE`, `ANSWER_PHONE_CALLS`, `READ_PHONE_STATE`, `MANAGE_OWN_CALLS`) | Without it calls go through the system dialer |
| Recents and recents widget | Call log (`READ_CALL_LOG`, `WRITE_CALL_LOG`) | Swipe-to-delete removes the entry from the system log |
| Contacts | Contacts (`READ_CONTACTS`, `WRITE_CONTACTS`) | Write is used for favorites, vCard import and deleting duplicates |
| Call recording | Microphone (`RECORD_AUDIO`) | Shizuku or root for two-way capture |
| Reminders and fake calls | "Alarms & reminders" (`SCHEDULE_EXACT_ALARM`) | Optional; without it alarms can be late |
| Call and message notifications | Notifications | Android 13 and later |
| Floating in-call note | "Display over other apps" (`SYSTEM_ALERT_WINDOW`) | Only for the floating note window |
| Volume-key Do Not Disturb | Accessibility service and Do Not Disturb access | See [Calls](./calls#smart-gestures) |
| Biometric lock | A fingerprint, face or device PIN in Android | |
| SMS | `READ_SMS`, `SEND_SMS`, `RECEIVE_SMS`, `RECEIVE_MMS`, `RECEIVE_WAP_PUSH` | See [Messages](../messages/) |
| SIP | Microphone, foreground service of type phone call | See [SIP and FRITZ!Box](./sip-fritzbox) |

## Make Telos the default phone app

Open **Phone settings > Default phone app > Set Telos Phone as default dialer**. The summary states what the
role is for: the in-call UI, answering, and mute and speaker.

| | Default phone app | Not the default |
| --- | --- | --- |
| Call button | Places the call through Android's telecom service, with the chosen SIM | Hands the number to the system dialer, which still asks you to confirm |
| In-call screen | Telos screen | The system's screen |
| Call recording, gestures, auto redial, screening | Work | Not available, they hang on the in-call service |
| Call log, contacts, keypad | Work | Work (read permissions needed) |

The role is requested through Android's role manager (Android 10 and later) or the older "change default
dialer" dialog. You can give the role back at any time in Android's default apps settings.

::: tip
Phone can be switched off in [Telos Store](../store/) like the other Telos apps, but it is never touched by the
crash guard because Android needs a working phone app.
:::

## Feature matrix

| Feature | Where | Needs default dialer | Status |
| --- | --- | --- | --- |
| Keypad, T9 search, speed dial, voicemail key | Keypad | no | stable |
| Network codes (MMI, USSD) | Keypad | no | stable |
| Recents with filters, grouping, SIM badges | Recents | no | stable |
| Contact list, A-Z index, favorites | Contacts, Favorites | no | stable |
| Contact page, notes, QR code, ringtone | Contact page | no | stable |
| Duplicate finder, groups, vCard import | Settings > Tools | no | stable |
| Dual SIM routing | Calls and settings | yes for choosing a SIM | stable |
| In-call controls, conference, notes | Call screen | yes | stable |
| Smart gestures | Settings > Gestures | yes | depends on the sensors |
| Auto redial | Settings > Calling | yes | stable |
| Call recording | Call screen, settings | yes | <Badge type="warning" text="device dependent" /> |
| Root recording backend | Settings > Call recording | yes | <Badge type="info" text="untested" /> |
| Call screening and block list | Settings > Privacy & Spam | yes | stable |
| Hidden contacts, stealth menu, app lock | Settings > Privacy | no | stable |
| Fake call, call reminders | Settings > Tools, call screen | no | stable |
| Cellular network mode | Settings > Cellular network | no, needs Shizuku or root | <Badge type="info" text="untested" /> |
| SIP / VoIP account | Settings > SIP | no | <Badge type="warning" text="experimental" /> |
| FRITZ!Box remote phonebook | Settings > Remote phonebook | no | stable |
| Encrypted settings backup | Settings > Encrypted backup | no | stable |
| Home screen widgets | Widget picker | no | stable |

## Home screen widgets and tile

| Item | Where | What it does |
| --- | --- | --- |
| **Recent calls** widget | Widget picker | Shows the names (or numbers) of your last 4 calls as text. Tapping it opens the Recents tab. It needs the call log permission and says "Grant call log permission" without it |
| **Dialpad** widget (direct call) | Widget picker | A button that opens the keypad |
| **Cellular** Quick Settings tile | Android's Quick Settings editor | Cycles the preferred network mode, see [Calls](./calls#cellular-network-mode) |
| Dynamic Island | Launcher settings or Telos System hub | Shows a running call when that source is on |

## Limitations

- Most call features need Telos to be the default phone app.
- Call recording quality and the other party's audio depend on the device.
- SIP and root features are untested on real devices.
- Gesture features use sensors and behave differently between phones.
- Phone has no export of settings except the encrypted backup, and no cloud sync.

## Where to go next

Use the pages listed at the top. If something does not work, each page ends with a troubleshooting table.

## Contact details and block-list availability

Opening a contact does not depend on a successful encrypted block-list read. The block control
shows loading, a verified blocked/unblocked state, or **Unavailable** with **Retry**. A database,
Keystore or native-library error is logged and leaves the contact details usable; unavailable is
never represented as unblocked. Coroutine cancellation remains cancellation. Failed block changes
do not show success or discard stored data.

The block database uses the current SQLCipher for Android integration with 16 KiB-aligned native
libraries. The existing database name, schema and wrapped passphrase are retained. There is no
plaintext fallback or automatic reset on a read failure. Automated coverage includes injected
read failures and a native encrypted-database write/read/reopen test, which passed on an Android
15 (API 35, x86_64) emulator. This does not verify an existing device database migration or runtime
behavior on a 16 KiB-page device. A specific device crash still needs its own crash trace to
establish its exact cause.

## Messages

The bottom navigation includes Messages. To make Telos the default SMS app, use Set in Messages: the Android SMS role is requested before SMS permissions. After a denied or suppressed request, Settings opens the system default-app picker. Conversation cards put the date below the name and keep search and New message on separate rows for large fonts. Scrobbling belongs to Music and Radio settings.

## Call photo, hidden contacts and caller information

Calls show a large contact photograph without cropping the original; initials appear if no accessible photo is available. Answer/Reject and Hang up remain separate from scrolling controls, including in landscape. The small call notification returns when you leave the full-screen call view.

Hide Contact protects every listed number, including +30, 0030 and Greek national forms. Contacts hidden by older releases also protect the remaining numbers in history. Existing hide-from-history and authenticated-unlock settings still apply. The toolbar trash beside overflow deletes the contact; use the labelled overflow action to clear its call history.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:272cdf6506da94d0ea2777910f7c96ab7f3257c8cf065ca6fd0c30d8b6b2ab8b -->

Enable **Online caller identification** under **Phone settings → Caller identification & blocking** or in an unknown number’s details. Telos uses white-pages.gr for eligible Greek numbers and checks public, unsaved incoming callers while the phone is ringing. A community name is shown as a suggestion with its source. An unlisted number, an unavailable directory or a result without a usable name or spam rating leaves the caller unidentified.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:c08a649fdee63e6bf8da94c53926604ecc7f336987383dcaddfee436aecfb4c5 -->

On supported Android versions, go to **Caller identification & blocking → Default apps → Caller ID and spam app**. You can choose an installed provider such as [Truecaller](https://support.truecaller.com/support/solutions/articles/81000401463-caller-id-and-spam-protection) and leave Telos selected as **Phone app**. [Android](https://developer.android.com/reference/android/telecom/CallScreeningService) gives the screening role to one app at a time. The chosen app provides its own caller alerts and screening. Telos does not import the provider's names, and the built-in community lookup has a separate setting.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

Deleting a contact requests Android write permission when needed, keeps the confirmation open if deletion fails, and returns from the deleted contact on success. Read-only contacts may still require changes in their source account.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:e6ce6506d842623802482ad21fee0fbd255e425f76575ea2b23e57a580b69c47 -->

With Telos set as the default Phone app, **End call** asks Android to disconnect the call shown on screen. If the call has already ended or Android no longer supplies a controllable call, Telos shows a brief message. The background call notification also offers **Hang up** for the call it shows.

<!-- /coderabbit-ai-generated:v1 -->


Missed-call popups resolve the current saved contact name even when a short ringing call ends before the in-call lookup completes. Recordings display saved names above their numbers and support name search; legacy filenames that stripped the international plus sign match only complete international numbers. The contact-delete trash action sits immediately beside the overflow menu and uses the existing permission-aware confirmation. Clear history is a separate labeled overflow action, available when history exists.
