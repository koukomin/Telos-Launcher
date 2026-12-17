# Telos Messages

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:b1f9e4a480f43072b813cce5bf5a80a47f8f6a0607570484cc1631fc65bef9b0 -->

Telos Messages shows text messages (SMS) and picture messages (MMS) as conversations with a reply field.
The inbox and composer take cues from [Google Messages](https://play.google.com/store/apps/details?id=com.google.android.apps.messaging)
and use the Telos theme. Open Messages from its own launcher entry or from [Telos Phone](../phone/). Opening an `sms:` link, or sharing
something to "Telos Messages", takes you straight to the conversation. In the standalone inbox, open
the three-dot menu, choose **Menu**, then choose **Phone** to switch to the dialer.

<!-- /coderabbit-ai-generated:v1 -->

::: warning MMS is experimental
MMS (pictures, videos, group messages) <Badge type="warning" text="experimental" /> <Badge type="info" text="untested" />
has not been tried on many devices and carriers. Sending and receiving pictures depends on your carrier's settings.
:::

::: info This section
- This page: the screens, permissions, the default SMS app decision and the feature matrix.
- [SMS and MMS](./sms-mms): sending, receiving, attachments, share targets, quick replies, scheduled SMS,
  notifications, storage and limits.
:::

## A tour of the screens

### Conversation list

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:3d42b5c0731e6a7d8f65d3e14a0fde66ed09a4fe98ca070beb6273f85d700e06 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:756741a601cb2c6819936fa478c6f01bbe4b034dbd0884e388e99497888c48da -->

| Element | What it does |
| --- | --- |
| Banner "Make Telos your SMS app ..." with **Set** | Shown while Telos is not the default SMS app. **Set** opens Android's confirmation |
| **New message** button | Asks for a number, then opens the conversation. An existing conversation with that number is reused |
| Search messages | Searches conversations and their texts. A progress indicator stays visible while the search is running |
| A conversation row | Contact photo or initials, name or number, a snippet, date and unread count. Tap the row to reply, or use its menu to pin or archive it |
| Archived and blocked messages | Open either list from the inbox menu when available. Use Back to return |
| Loading and empty states | A progress indicator appears while messages load; an empty message appears after loading finishes |

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:09fd148977a8ffaed0ac301afcc91074037a834b781339143fd6ad71131aba4e -->

If the SMS permissions are missing, the tab shows "Allow Telos to read and send text messages to see and answer
them here." with an **Allow** button. The same screen can open Android app settings if access was denied.

<!-- /coderabbit-ai-generated:v1 -->

### A conversation

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:cbfeb736a1e4077334b27c2ecda1ae7543d1346bf69652ad0195d0067e601d65 -->

| Element | What it does |
| --- | --- |
| Header | Go back, rename the conversation, search or open its actions |
| Message bubbles | Messages appear by day; outgoing ones show their delivery status. Tap or long-press a message for copy, speak or delete actions |
| Attachments | Use **+** when Telos is the default SMS app. Image previews appear in the composer; remove one or all before sending |
| Reply and send | Text goes as SMS; attachments or multiple recipients use MMS. A chosen external messenger can open first, with SMS fallback |
| Delay send | Waits three seconds before sending |
| Schedule | Choose the date and time for a one-recipient text |
| Send with | Select the SIM when two SIMs and phone permission are available |
| Encryption | Optional Telos-to-Telos encrypted SMS; start a session from the composer. MMS is not encrypted |
| Block | Block or unblock a single sender from the conversation menu |
| History search | Matches are highlighted within the conversation. Use the arrows to move between them or **Search older messages** to find earlier matches |

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:6f55b64e0462fb4ea1a2729fa9e97a61c8fa59fd826485ca2e8add0861af7c6c -->

When an established encrypted SMS session cannot encrypt a message, sending fails and the draft stays available. Text or attachments changed during an earlier send remain in the composer.

Deleting a message or conversation requires confirmation. If deletion fails, the dialog stays open; a conversation may have been partly deleted, so check its remaining messages before retrying.

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:91fea2170bd18cbcf5b20c7ebf207a6817f2859589221d7301e574901a710f6e -->

Scheduled encrypted messages are sent only if their session and SMS permission are available. Notification, popup, and call-decline replies also use an established encrypted session when encryption is enabled. The popup keeps your reply if sending fails.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:85d345183b508a0dcdd3720f6b185ffd56d5a5a2408b43072888ec13852534a9 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:64c8552eec9a96b83ec018b4edd81534a58113e9e952fc3d5e3068c95d414c64 -->

Opening a conversation marks it read. Notifications and their actions are kept separate for each sender. The MMS size check limits memory use for oversized non-image files.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

## Permissions

| Needed for | Permission | When |
| --- | --- | --- |
| Reading and sending | SMS (`READ_SMS`, `SEND_SMS`) | Asked when you tap **Allow** |
| Receiving SMS and MMS | `RECEIVE_SMS`, `RECEIVE_MMS`, `RECEIVE_WAP_PUSH` | Used when Telos is the default SMS app |
| New message notifications | Notifications | Android 13 and later |
| Scheduled messages on the exact minute | "Alarms & reminders" | Optional, see [SMS and MMS](./sms-mms#scheduled-sms) |
| Pictures from the picker | The normal Android picker, no extra permission | |

## Default SMS app or not

Android allows exactly one default SMS app. Telos asks once, and you can give the role back at any time in
Android's default apps settings.

| | Telos is the default SMS app | Not the default |
| --- | --- | --- |
| Reads existing messages | Yes | Yes |
| Stores received messages | Yes | No, the system app does |
| Notifies about received messages | Yes | No |
| Sends from the message field | Yes, into the system message store | Text only, through Android's SMS service. A private copy is kept in Telos (up to 500) |
| Sends pictures and MMS, group messages | Yes | No |
| Answers other phone apps' "reply with a message" requests | Yes | No |
| Receives `sms:` links and shared files | Yes | Yes, but the system may offer another app |

::: tip
If you try Telos Messages next to another app, leave the other one as the default. Telos then only reads, and the
system's own messaging app keeps everything.
:::

Because the system database is shared, switching the default SMS app back to another app later does not lose
your history.

## How it works

| Part | Role |
| --- | --- |
| Messages tab | Lists conversations, shows threads, sends replies |
| System SMS database | Where messages are stored. Telos reads it and, as default app, writes to it |
| Phone's messaging service | Does the actual SMS and MMS network transfer |
| Compose entry (`ComposeSmsActivity`) | Receives `sms:` links and shared content and forwards them to the Messages tab |
| Receivers | SMS deliver, WAP push (MMS announcements), MMS download and sent results |
| Respond-via-message service | Lets a phone app send a quick reply through Telos when Telos is the default SMS app |

## Feature matrix

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:cbf544703c1ad33c0009b076ac2ef41bdd47cdd9eff388e7c25805c545671371 -->

| Feature | Status | Needs default SMS app | Where |
| --- | --- | --- | --- |
| Read conversations | stable | no | Messages tab |
| Send a text | stable | no | Reply field |
| Receive, store and notify | stable | yes | |
| Send and receive pictures, videos (MMS) | <Badge type="warning" text="experimental" /> | yes | **+** button, notifications |
| Group messages | <Badge type="warning" text="experimental" /> | yes | Reply field with several recipients |
| `sms:` / `smsto:` / `mms:` / `mmsto:` links | stable | no | Compose entry |
| Share text, pictures, videos into Telos Messages | stable | no (attachments need yes) | Share menu |
| Prefilled text from a link | stable | no | `sms_body` or `?body=` |
| Reject with SMS | stable | no (needs the SMS permission) | Phone settings > Calling |
| Scheduled SMS | stable | no | Phone settings > Tools |
| Choose the SIM for a message | stable | no | **Send with** chips (two active SIMs, Phone permission) |
| Block a number, blocked messages | stable | no (to store and silence them: yes) | Thread header, **Blocked messages** |
| Hidden contacts stay out of the list | stable | no | Phone settings > Privacy |
| Search and archive conversations | available | no | Inbox and row menu |
| Delete conversations or messages | available | yes | Row or message menu |
| RCS | not available | | |
| Optional encrypted SMS between Telos users | available | no | Phone settings |

<!-- /coderabbit-ai-generated:v1 -->

## Where each setting lives

| Item | Location |
| --- | --- |
| Default SMS app | Messages tab, banner with **Set** |
| Reject with SMS template | Phone settings > Calling > Reject with SMS (up to 160 characters, default "I'll call you back") |
| Scheduled SMS | Phone settings > Tools > Scheduled SMS |
| Hidden contacts and PIN | Phone settings > Privacy |
| Secure call screen, phone lock | Phone settings > Privacy and Incoming call |
| Enable or disable the app | [Telos Store](../store/). While Messages is off, Phone hides the SMS icon from the bottom bar |

Messages has no settings screen of its own.

## Limitations

- <Badge type="info" text="untested" /> MMS across devices and carriers.
- Not the default app: no receiving, storing or notifying, no MMS, text replies only.
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:b2d3409ca3841e9aff40f7a7bdad35441c9d0b939c75ea8413c3cc8bb3182574 -->

- Blocking: if Telos is not the default SMS app, the system messaging app still stores and notifies about messages from blocked numbers.
- RCS is not supported. Optional encrypted SMS works between Telos installations with an established session; ordinary SMS and MMS are not encrypted by that feature.
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:bc15d0f84df7b72ac629a5b8312a9b2ca98fcf5de549a26386661d21ba2e1639 -->

- Drafts are stored separately per conversation in encrypted, app-private storage and can be restored after process death. A warning appears when saving is unsuccessful.

<!-- /coderabbit-ai-generated:v1 -->
- MMS requires access to every selected attachment. If a file cannot be read or exceeds the size limit, sending fails and the draft remains available.

<!-- /coderabbit-ai-generated:v1 -->
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:41975ae27f0979f375beb7059b1db10188c0b61623bbdc694fdaf4620d7f2fdc -->

- A thread initially loads the newest 500 SMS and 200 MMS. Use **Load more** at the top to see older messages. Inbox search scans the available local history.

<!-- /coderabbit-ai-generated:v1 -->

## Troubleshooting

| Problem | Try this |
| --- | --- |
| No messages listed | Tap **Allow** and grant the SMS permissions |
| New messages do not appear or notify | Make Telos the default SMS app; otherwise the system app receives them |
| Cannot attach a picture | The **+** button is shown only for the default SMS app |
| Picture message fails | Check mobile data and the carrier's MMS (APN) settings. Pictures are shrunk, see [SMS and MMS](./sms-mms#attachments-and-limits) |
| Scheduled message is late | Allow "Alarms & reminders" for Telos |
| Messages from a number are missing | The contact may be hidden. Unlock hidden contacts |
| Telos Messages is missing from the share menu | Install Messages again in [Store](../store/) |

::: details Is anything sent to Telos servers?
No. The messaging code reads and sends through Android's SMS and MMS services and has no upload feature. Messages
move only between your phone, the system SMS service and your carrier.
:::
