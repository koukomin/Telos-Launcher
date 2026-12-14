# Contacts, favorites and the contact page

The contact list, the favorites tab, the contact page with its action buttons, and the contact tools (groups,
duplicate finder, vCard import and sharing). Telos Phone reads and writes the **Android contacts**; it has no
contact database of its own, apart from the notes, hidden numbers and defaults it stores in its settings.

## The lists

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:5c0bf4917140aecc6a095f16ff9738b8d1adbcd21776faf6cd11924252ab03b1 -->

The standalone [Contacts app](../contacts/) opens the same Android address book as Phone. Use it for vCard export, password protection and optional online lookups.

**Contacts** and **Favorites** are the same list screen. Favorites shows only starred contacts.

<!-- /coderabbit-ai-generated:v1 -->

| Element | What it does |
| --- | --- |
| Search field (top of the Dialer screen) | Filters by name or number. The match is highlighted in the row |
| A-Z index on the right edge | Tap a letter to jump to it. Hidden while a search is active |
| Section letters | Contacts are grouped by the first letter of the name |
| Contact photo or initials | Shown at the left of every row |
| Green phone button at the right | Calls the contact's default number (see below) |
| Tap a row | Opens the contact page |
| Swipe right | Starts a text message to that number (an `smsto:` link, see below) |
| Swipe left | Calls the contact. Honors **Confirm before calling** |
| Long-press a row | Sheet with Call, Message, Contact Details, Share and Block number |

The account chip selects **All accounts** or individual account names/types, including local/device contacts. Selection persists. Android aggregates linked raw contacts: an aggregate appears if any selected account owns it, and its full linked fields remain available. Email-only contacts stay visible with their Call button disabled. Telos cannot display contacts that have not synced to Android or bypass work-profile restrictions.

Long-press a contact or open its details to **Edit** in the installed Android contacts editor or **Delete** after explicit confirmation. Deleting an aggregate removes its linked raw contacts across accounts; read-only provider failures are reported. Duplicate-contact groups show each contact’s account memberships; nothing is automatically merged.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:8303cf9a7558f0be6d02881bc1baa7a3d7e0f7ea7b0a735586a1a575469e785a -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:e3968478c65cf2a9219fd583f4499af08f90aaf08835d37a77097668cb2069fa -->

Recent calls resolve current names/photos from the contact directory, rather than relying only on the call log’s cached photo.

When editing labels in Telos Contacts, a membership change that conflicts with a concurrent update or a read-only record is rejected; refresh the list before retrying.

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:68ebc2d30fdadc5404fe80e0469558449e3b48c5bff16bd9ea8977b50d5cc624 -->

A move to an existing writable contacts account is supported for a single writable contact with standard fields. Photos, labels, linked records, provider-specific fields, and read-only data prevent the move so the original remains in place. Use the account provider’s contacts app for those contacts.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

::: info The list screen also has a starred filter
The list screen can show a star filter and a strip of favorites at the top. In Phone these are hidden because
the tabs of the Dialer screen already do the job. The Favorites tab behaves the same way as the filter.
:::

### Which number is called

Tapping the green button, swiping or using a speed dial calls the **default number** of the contact: the one you
marked with **Set as default** on the contact page, or else the first number. Tapping a row when **Tap to call**
is off opens the contact page instead.

On the contact page, **Default call** and **Default message** choose the phone/SMS or an installed messenger
(Signal, WhatsApp, Telegram including Forkgram, Mercurygram and other common forks, Viber). A messenger call that cannot start falls back to a
normal phone call. A messenger chat that cannot start falls back to SMS. Telos does not use those apps' servers.

## The contact page

Open it by tapping a contact, a recent's photo, or **Details** in the long-press sheet.

### Top bar

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:d04a29885d218025e640938342ee7f2cec744057f9add8c84e2874a610118440 -->

| Button | Effect |
| --- | --- |
| Star | Adds or removes the contact from favorites (writes to the Android contact) |
| Share | Shares the contact as vCard text to any app |
| Trash | Clears the call history with this contact, after a confirmation. Enabled only when there is history |

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:83e383db4c84bc6348b7a0bfc786bafbc19a95e34bf8a9cb25d0a7805484ba64 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:10e5ca9af869bcf48a13d500ba47d39abfe8dc32975067266acfa0619275cf1f -->

Contact-specific history deletion scans the full Android call log for the contact’s numbers. It requires call-log read and write permissions and reports a failure if the provider cannot complete deletion. Other numbers are left alone. <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:595753bd8f644124323dbf5a3784b8df6f202aab0b2d5763b6f7cb1ecba28d52 -->

If a number could match only by a suffix or an uncertain international format, deletion stops without removing any calls and explains how to review the number formats or delete those entries individually.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->



<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:bab48358b4b358f59d83dcbd363c2cd3bc0909a72be360c00dfb97695f5f9963 -->

<!-- /coderabbit-ai-generated:v1 -->

### Header and action cards

<!-- /coderabbit-ai-generated:v1 -->

- Large photo, name, company, job title and birthday when the contact has them.
- **Message** starts a text message to the default number. It is an `smsto:` link, so Android opens the messaging
  app that handles it. Telos Messages is one of the candidates, see [Messages](../messages/).
- **Call** calls the default number.
- **Video** opens a WhatsApp chat for the number. Voice and video calls through chat apps are listed below.
- **Email** opens your mail app when the contact has an address.

### History and numbers

- The last 8 calls with this contact, with type, time and duration.
- One card per phone number. Tapping it calls that number. With more than one number, a **Set as default** button
  chooses the default (stored per contact). Every number is labeled "Mobile" on this card.

### Integrations

Buttons for **WhatsApp, Telegram, Signal and Viber** open the other app, so it must be installed. For each app that
adds a voice or video entry to the Android contact, additional call buttons appear. They work only when that
app has synced its entry into your contact.

### Other cards

| Card | What it does | Stored where |
| --- | --- | --- |
| "Always use this SIM for this number" (1, 2) | Per-number SIM, only with two SIMs. Tap again to remove | Phone settings (device) |
| "Call over SIP" | Calls the number through your SIP account. Only when SIP is registered and not set to receive-only | Needs [SIP](./sip-fritzbox) |
| Notes | A free text note per number, also shown during calls | Phone settings (device) |
| Copy number, Remind me, QR code, Speed dial, Ringtone | See the next table | |
| Hide contact, Unhide contact | Adds or removes the number from hidden contacts | Phone settings |
| Require biometric to call | Adds the number to the list guarded by the biometric check | Phone settings |
| Block number, Unblock number | Adds or removes the number in the Telos block list | Telos block database (not Android's list) |

| Chip | Effect |
| --- | --- |
| Copy number | Puts the default number on the clipboard |
| Remind me | "Remind me to call back" in 5, 15, 30, 60 or 180 minutes. A notification opens the keypad with the number |
| QR code | Shows the contact as a QR code that another phone's camera can read (a vCard with name, numbers, emails) |
| Speed dial | Choose a slot from 1 to 9. Then long-press that digit on the keypad |
| Ringtone | Opens Android's ringtone picker and stores it as the contact's ringtone in the Android contact |

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:dfa582ec0931f9bd6305bc4da925661c77966d1524c3c75001d64cfe10b2022f -->

Choosing Silent in the Android ringtone picker silences that contact; choosing Default uses the device ringtone.

::: warning Notes, hidden numbers and defaults are not contact data

<!-- /coderabbit-ai-generated:v1 -->
Notes, per-number SIM, default numbers, hidden numbers, speed dials and block entries live in Telos settings, not
in your Android contact. They are not synced to your Google account and are lost when you clear Telos data. Use
the [encrypted backup](./privacy-screening#encrypted-backup) to keep them.
:::

## Contact tools

Under **Phone settings > Tools**.

| Tool | What it does |
| --- | --- |
| Fake call | Schedules a simulated incoming call, see [Calls](./calls) and below |
| Contact groups | Lists the system and Google contact groups that are visible, with their member count. Tapping a group opens the Contacts tab. It does not filter by that group |
| Scheduled SMS | See [Messages](../messages/sms-mms#scheduled-sms) |
| Duplicate contacts | Finds contacts that share a number of 7 or more digits |
| Import vCard | Imports a `.vcf` file |

### Duplicate contacts

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:2ac7f9189e04671e8353a782840365285892f9dd1f4da443e9c3801976e05c0c -->

The finder groups contacts by shared number. **Merge** links their Android contact records, preserving their fields and accounts. If the contacts have changed since the list was loaded, refresh and review them again.

You can also **Open** a contact, choose **Keep first, delete extras**, or use **Keep first in every group, delete extras** at the bottom. Both delete actions ask you to confirm and say how many contacts will be deleted.

<!-- /coderabbit-ai-generated:v1 -->

::: danger Deleting is permanent
Both buttons **delete the other Android contacts** with all their data. They are not merged field by field. Telos
asks once to confirm and has no undo. Back up your contacts (export a `.vcf`
in your contacts app) first.
:::

### Import vCard

1. Open **Phone settings > Tools > Import vCard** and pick a `.vcf` file.
2. Telos reads each card: the name (`FN`, or `N` if there is no `FN`), every `TEL` and every `EMAIL`.
3. A message says how many contacts were imported.

Imported contacts are stored on the phone only (no account) and every number is typed "Mobile". Photos,
addresses, birthdays and other fields in the file are ignored. Several cards in one file are supported.

### Fake call

**Tools > Fake call**: enter a caller name and number (the chips Boss, Mom and Doctor fill in sample values),
choose a delay in seconds (5, 10, 30 or 60, or type your own) and tap **Schedule fake call**. At the chosen time a
call screen rings over the lock screen with that name. Answering shows a running timer; hanging up closes it. Only
one fake call can be scheduled at a time, and **Cancel scheduled** removes it. It uses an exact alarm when
"Alarms & reminders" is allowed.

## Settings summary

| Setting | Where | Default | Effect |
| --- | --- | --- | --- |
| Tap to call | Calling | on | Row tap calls or opens the contact page |
| Confirm before calling | Calling | off | Asks before calling from lists |
| Notes | Calling | | Lists all notes. Shows "No contact notes yet." when empty |
| Speed Dial Setup | Speed Dial Setup | empty | Slots 1 to 9 |
| Hide from contacts tab | Privacy | on | Hidden numbers disappear from this list until unlocked |

## Limitations

- Account filtering applies to Android aggregate membership; it does not split linked raw contacts into separate editable rows.
- There is no add-contact form in the list screen. Use the keypad's "Add to contacts" or your contacts app.
- Contact groups are shown but cannot be edited or used as a filter.
- vCard sharing sends text, not a `.vcf` file attachment. Photos are not included.
- The "Video" card opens WhatsApp, not a generic video call.

## Troubleshooting

| Problem | Try this |
| --- | --- |
| "Telos needs access to your contacts" | Grant the Contacts permission |
| A contact is missing | It has no number, or its number is in the hidden list. Unlock hidden contacts |
| Chat app buttons are missing | The other app has not added call entries to the Android contact yet, or is not installed |
| Duplicates were removed by mistake | Restore the contact from your account's trash or a backup. Telos cannot undo |
| vCard import says 0 contacts | The file has no `TEL` or `FN` lines, or the Contacts write permission is missing |
