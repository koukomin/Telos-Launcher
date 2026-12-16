# SMS and MMS in detail

How sending, receiving, pictures, group messages, share targets, quick replies, scheduled messages and
notifications work, with the numbers and limits taken from the code. For the screens and the default-app decision
see the [Messages overview](./).

## Getting started

1. Open **Phone > three-dot menu > Messages** and tap **Allow** to grant the SMS permissions.
2. To receive, store and be notified, tap **Set** in the banner and confirm Android's dialog.
3. Tap **New message**, enter a number and tap **Write**, or open an existing conversation.

## Sending

| Case | What happens |
| --- | --- |
| One recipient, text only | Sent with Android's SMS service. Long texts are split into several parts automatically |
| Default SMS app | The message is first written to the system message store as *outgoing*, then sent. The result (sent or failed) updates the entry |
| Not the default app | The system does not store what another app sends, so Telos keeps a private copy in its own files (newest 500). It appears in the conversation, and a conversation that only has sent messages is still listed |
| Several recipients | Sent as a group MMS. Needs the default SMS app, otherwise "The message could not be sent." |
| With attachments | Sent as MMS. Needs the default SMS app |
| No SEND_SMS permission | The reply field fails; the quick-reply and scheduled-SMS paths open your messaging app with the text prefilled instead |
| Empty text and no attachment | The **Send** button stays disabled |

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:30c17451839df7515b657da0b8358e24ecf7af5857187ad29c97c7f8178ec5f1 -->

Outgoing SMS stays **Sending** until every part reports success. Telos shows **Sent**, **Delivered**, **Not delivered**, or **not sent** as the available reports arrive. Delivery reports depend on the carrier and can remain unavailable. When Telos is not the default SMS app, it tracks the copies it sends in its private log; the other SMS app may show different status. MMS shows send status, not recipient delivery.

<!-- /coderabbit-ai-generated:v1 -->

### Choosing the SIM (dual SIM)

When two or more SIMs are active **and** the Phone permission (`READ_PHONE_STATE`) is granted, the thread composer
and the Scheduled SMS screen show **Send with** chips, one per SIM. The SIM you used last is remembered per
conversation and preselected next time; the chosen subscription id is stored with the message (also for scheduled
messages). Without that permission, or with a single active SIM, no chooser is shown and Android's default SMS SIM is
used.

## Blocking numbers

In the header of a conversation with a single recipient, **Block number** adds the number to the Telos block list;
**Unblock** takes it off again. Group conversations have no such button.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:a3acc521816f7a66be56d6511b99d576c03f0b4ef70527b7a25a2cb5e7e3b611 -->

| Topic | Behavior |
| --- | --- |
| Shared list | It is the same block list that [call blocking](../phone/privacy-screening#call-screening) uses: a number blocked here is also blocked for calls, and the other way round |
| Blocked senders | Their SMS and MMS get **no notification** and are not shown in the conversations. They are kept in **Blocked messages** instead (button on the conversation list while there are some) |
| Blocked messages screen | Lists the kept messages and the **Blocked numbers**, where you can unblock a number |
| Capacity | At most 500 messages are kept; the oldest are dropped first. MMS attachments are kept in private app storage |
| Unblocking | When Telos is the default SMS app, the kept messages of that number are put back into the conversation |
| Limit | Not the default SMS app: the system messaging app still stores and notifies about messages from that number. Telos cannot prevent that |

## Receiving

As the default SMS app:

1. Android delivers the SMS to Telos. It is written to the system inbox as unread, with the original send time kept.
2. A notification is posted (see [Notifications](#notifications)).
3. The conversation appears in the list.

An MMS arrives in two steps. A *push message* announces it, then Telos asks Android's phone service to download it
over mobile data. The result is read, stored in the system message store and notified. If the download fails, the
announcement is dropped and nothing is stored.

Not the default app: nothing is received or stored by Telos, and no notification is posted. The system messaging app
does all of it. Telos only reads the system database when you open the tab.

## Attachments and limits

### Pictures and videos

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:f00867b4fddb8a0a9c7365ab3b40ad4855773186db0a77629768ff2b768e99b5 -->

- Use **+** below the reply field to select attachments when Telos is the default SMS app. The composer previews images and offers a remove control for each item.
- Pictures and videos can also be shared into Telos Messages. Unsupported file types are not sent.

<!-- /coderabbit-ai-generated:v1 -->

### Size limits for MMS

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:e9d995589985d0292cd75c2e5d6f3ee3177cb1117b74c7cdfa6c5d2fe546fbdf -->

Carriers only accept small messages, so Telos shrinks pictures before sending. Large non-image files are checked without loading the entire file into memory.

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:af3cbd45a69de3ffb8eea227e1329705b3853fa31c8bebd57edec5cff7742e84 -->

| Item | Behavior |
| --- | --- |
| Pictures | Scaled so the longer side is at most about 1600 pixels, then compressed as JPEG below 600 KB |
| Videos and other files | Sent unchanged if each file is at most about 2.4 MB |
| Text | Sent as a text part together with the attachments |
| Transfer | Android's phone service sends it with the carrier's MMS settings (APN) over mobile data |

If any attachment cannot be read or prepared, the whole send fails and the draft stays available. Carrier size limits can be lower.

<!-- /coderabbit-ai-generated:v1 -->

### Shared files

"Telos Messages" appears in the share menu of other apps for a **text, picture or video** (single or several).
Telos copies the shared files into a temporary cache before the other app's permission expires:

- up to **10 files**, each under **25 MB**,
- the copies are cleaned up after about an hour,
- the entry exists only while the app is installed in [Store](../store/).

## Links with a prefilled text

Telos opens `sms:`, `smsto:`, `mms:` and `mmsto:` links. An `sms:` link can carry a number and a text, as
`sms_body` or `?body=`. Telos opens the Messages tab with the number and text already filled in. Nothing is sent
until you tap **Send**. If no conversation with the number exists, an empty one is opened.

## Quick replies

| Where | What | Needs |
| --- | --- | --- |
| Incoming call screen, **Reject + SMS** | Declines the call and sends the template | `SEND_SMS` |
| Missed-call popup, **Message** | Sends the same template to the caller | `SEND_SMS` |
| Other apps' "reply with a message" | Handled by the respond-via-message service of Telos | Telos is the default SMS app |

The template is set in **Phone settings > Calling > Reject with SMS**. Default text: "I'll call you back". Maximum
160 characters. Leave it empty to turn it off.

## Scheduled SMS

**Phone settings > Tools > Scheduled SMS**.

1. Enter the **Number** and the **Message**.
2. Tap **Pick time and save**, choose the date, then the time.
3. The message appears in the list below with **Cancel**.

| Topic | Behavior |
| --- | --- |
| Exact time | With "Alarms & reminders" allowed the message goes out on the chosen minute. The screen has an **Allow** button. Without it the system can delay it by a few minutes |
| Phone off or restarted | The alarms are set again at boot. A message that was overdue goes out about 5 seconds after boot |
| Cancel | Removing a scheduled message prevents its alarm from initiating a send. Messages already handed to Android cannot be recalled |
| Failure | If sending fails (for example the SMS permission is missing), the message stays in the list instead of vanishing |
| Storage | The list is kept in Telos' private preferences, in plain text |
| Limits | Text only, one recipient, no recurring messages |
| Encryption | A message scheduled for an established encrypted SMS session remains protected even if the setting changes. If encryption or SMS permission is unavailable, it stays in the list |

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:159fc95af16108e6e2e6519f50d7b7108e39abb3ddac0cab44e525362ddd086c -->


<!-- /coderabbit-ai-generated:v1 -->

After fixing an encryption or permission problem, cancel and schedule the message again to retry it. Older schedules use the encryption setting and session available when the alarm fires.

<!-- /coderabbit-ai-generated:v1 -->

## Notifications

As the default SMS app Telos posts a notification on the *Messages* channel (high importance) for each received
message. There is one notification per sender; a new text from the same sender replaces the previous one. Tapping
it opens the Messages tab, not the single conversation. The notification permission is needed on Android 13 and
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:c51761cd9eca8dc46253ef27a3029ee01e71ebbacf507cef20f3c9699d43ac28 -->

later. When Telos is not the default app it posts none.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:5d2676ba7d89a8355202efe1b4358197ff5db78c92c684cd6f311bffd7d8a9fb -->

Notifications and their reply, read, and speak actions stay with the correct conversation.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:9e59ec115c4661135e6d9317e350c8a020ee1d623015ca69567d9bfd0f3b57eb -->

A message from a **hidden contact** is announced as "New message" without the sender and without the text.

Notification and call-decline replies use the established encrypted SMS session when encryption is enabled. If sending fails, Telos reports the error and attempts to mark the reply as not sent in the conversation. Popup replies remain in the popup after a failure.

<!-- /coderabbit-ai-generated:v1 -->

## Privacy

| Topic | Behavior |
| --- | --- |
| Hidden contacts | A conversation with a hidden number is not listed while hidden contacts are locked. See [Phone privacy](../phone/privacy-screening#hidden-contacts) |
| Display filter only | The message is still received and stored by Android. The system messaging app may show it and notify you |
| Upload | None. MMS transfer is done by Android with your carrier |
| Shared files | Copied to the cache and removed after about an hour |
| MMS working files | Written to the cache for the transfer and shared with Android's phone service only |

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:9b25a37ed1134ee00fabde68bf442718cbb9ff6479c04244427dfd4a15c341a7 -->

## Limitations

- <Badge type="warning" text="experimental" /> MMS is untested across carriers.
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:ca0a16ea4b8f1a7228688375b36c5ddc901457fe2bff321e8c7a17aa071857f2 -->

- SMS delivery reports depend on the carrier; MMS delivery reports are not supported. The SIM chooser needs two active SIMs and the Phone permission.
- Drafts are stored separately per conversation in encrypted, app-private storage excluded from Android backup. Saving and restoring large or unavailable attachments can fail; the composer shows a warning. Restored attachments use private cache files for sending.

<!-- /coderabbit-ai-generated:v1 -->
- If any attachment cannot be prepared, the whole send fails and its draft remains available. Non-image files over about 2.4 MB and images that cannot be compressed under the limit are rejected.

<!-- /coderabbit-ai-generated:v1 -->

## Troubleshooting

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:28dc77d67aa534233b0a5ad0b7bcc34de632e01b522aece2104c386c9519dcd8 -->

| Problem | Try this |
| --- | --- |
| "The message could not be sent." | No signal, a group or MMS without being the default app, or missing SMS permission |
| "not sent" under a message | The carrier or phone service reported a failure. Send again |
| A picture arrives small | Pictures are shrunk to about 600 KB and 1600 pixels |
| An attachment cannot be sent | Check file access and size; remove or reduce it, then retry |
| No notification for new texts | Telos is not the default SMS app, or notifications are off |
| An MMS never downloads | Mobile data is off or the carrier's MMS settings (APN) are missing |
| Scheduled message is late | Allow "Alarms & reminders" for Telos |
| Shared picture is missing | Telos copies at most 10 files of under 25 MB each |

<!-- /coderabbit-ai-generated:v1 -->
