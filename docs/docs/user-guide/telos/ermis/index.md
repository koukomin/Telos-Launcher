# Ermis

![Telos Ermis](https://raw.githubusercontent.com/koukomin/Telos-Launcher/main/docs/public/img/telos-development-19-ermis.webp)


<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:4ca432ab4396c3809b0631545335180a7b1f2382d931fa12d92644cba178be1b -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:0e76efd97049e199c7cb899efa1fb1b8d5aa283e556ce5aa0cf7895239509177 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:5f552947ec2f52cbe0e728419b4e8eed58943cd7d4f306dcd301cf562b059421 -->

Ermis reads and sends mail natively over IMAP and SMTP. Privacy Mailboxes provide separate shortcuts that open supported webmail in a browser. After a successful mailbox sync, Ermis shows its time for the selected account and folder. For All accounts, the oldest account time is shown once all accounts have synced. <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:3af34c77cd2fcc9166e3487ee5653e3ea9c022aa859dcd1e6033e94e96d50de6 -->

The mailbox list control switches between Compact and Comfort spacing independently of Files. Choose Pin · More actions and tap stars to add shortcuts for accounts, starred mail, drafts, sync or folders.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

## Connect an account

Open **Mail accounts → Add account**. Enter your email address, password (or provider app password), IMAP server and SMTP server. The username defaults to your email address. IMAP uses verified TLS, normally port 993. SMTP supports implicit TLS (normally 465), or required STARTTLS (normally 587). Both servers are verified before the account is saved. Invalid certificates and plaintext connections are not accepted.

Gmail supports an app password and an optional **Google / microG sign-in** button. This opens Android's account chooser and requests the selected authenticator's mail-access token with user consent. It works only when that installed authenticator grants the requested mail scope to Telos; it is not a bundled Google OAuth client or a guarantee that Google will approve access. If the provider refuses or requests unsupported configuration, use an app password. OAuth accounts use XOAUTH2, and background checks request refreshed tokens from the authenticator; tokens are not saved in the mail vault. Credentials are encrypted with an Android Keystore key. Removing an account removes its local credentials and mail cache, not its messages on the server.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:0c057ad97c9d9e45f14a3cc2efc74317b054bad51f47c34868c7cbf964d6698a -->

## Privacy Mailboxes

Open **Telos Settings → Privacy Mailboxes** or **Ermis → Mail accounts → Privacy Mailboxes**. Choose **Open in browser** to sign in at the provider's website. **Add** saves a shortcut in Ermis's Mail accounts; **Remove** removes that shortcut. It does not sign you out of the provider or delete any messages. Telos stores only the selection of providers.

| Provider | Instructions |
| --- | --- |
| Proton Mail | Sign in at [Proton Mail](https://mail.proton.me/). Proton has no direct IMAP connection from Android; [Proton Mail Bridge](https://proton.me/mail/bridge) provides IMAP on a computer with an eligible paid plan. |
| Tuta Mail | Sign in at [Tuta Mail](https://app.tuta.com/). [Tuta does not support IMAP](https://tuta.com/blog/desktop-clients-tutanota#security-first-approach-no-imap-no-compromises). |

The shortcuts do not add messages to **All accounts** or generate native Ermis notifications. For background alerts, use the provider's official app. Attachments and contacts inside the web inbox stay under the provider's controls.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:b41848e34cb463aebcf3c35dd5924fe0499de61351064d8c53d8e6fdb80e310a -->

## Read and send

Ermis shows the mailbox beside an open message when the window has enough space. In a smaller window, messages open in their own view. Reply and Compose still open a separate editor.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

Use **All accounts** or an account chip to filter the inbox. Search matches cached sender, subject and preview text. Starred mail has a separate filter. **Sync** checks the server; periodic checks run through Android WorkManager and can be delayed by battery restrictions. Notifications require Android notification permission.

Open a message to read its text, reply, save a note or save an attachment using the Android document picker. A formatted HTML view preserves passive tables, headings, lists and links, with a plain-text toggle. Scripts, forms, styling supplied by the sender and images are stripped; the local renderer independently blocks all network/resource requests. Links open in the browser only after a user tap. Large HTML falls back to plain text; formatted HTML is limited to 200,000 characters and is not kept in the disk mail cache. MIME depth, part count and body sizes are bounded. Opening a message also enforces a cumulative 24 MB raw multipart parsing budget across nested parts, so unusually large or deeply nested messages may be refused before their attachments can be listed. Saving an attachment uses the same selected MIME structure that produced the attachment list. The client keeps at most 1,000 cached messages, with a combined in-memory body budget of 2,000,000 characters. Only the selected message retains a large body or formatted HTML; other bodies are shortened to at most 32,000 characters or refetched on opening. The current folder showing its latest 150 messages. This is not a complete offline archive. Search filters cached sender, subject and preview. Search recent mail on server searches sender, subject and message body among the latest 5,000 messages in the selected account/folder and returns at most 100 matches; it is explicitly not an unbounded whole-mailbox search. Notes are stored locally; Gmail accounts also synchronize note sidecars in the Ermis-Notes folder, keyed by Message-ID. Conversation grouping uses Message-ID, In-Reply-To and References within each account, rather than grouping unrelated mail with the same subject. Open the conversation count to choose among cached replies in a scrolling list. Choose an account and open Folders to browse existing selectable IMAP folders/labels, then select one to synchronize it. All accounts shows Inbox only. Folder roles come from server SPECIAL-USE metadata or conservative exact-name fallbacks; unmatched localized folders remain selectable by name. Use New folder to create a custom IMAP mailbox, or Rename beside a custom leaf folder to rename it. Existing target folders, special-use folders and folders containing children are never renamed. The server must permit the operation. Multi-label editing is not implemented.

**Compose** selects the sending account and accepts To, Cc and Bcc recipients, a subject, message and file attachments. Bcc recipients are included in the SMTP envelope without disclosing their addresses in the transmitted message headers. The file picker can access document providers, including compatible cloud storage providers. Telos Files private connections are not automatically document providers. For large files, upload separately and paste the sharing link; Ermis does not silently upload attachments to a third party. A send action is explicit and reports server failures; a failed request is never automatically resent. Each outgoing message is limited to 20 MB of attachments in total and 15 MB per file. An error closing an SMTP connection after server acceptance does not turn a successful send into a failure. SMTP success is reported separately from a failed Sent-folder copy, so the user is not told to resend an already sent message.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:c9c8c7ffc0fc2f2e5357255956ed615e950b27e1212eb540bda3da02d77ba837 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:360345b503df44b4290a09ebb1bf0d56b41d27f121a8260dd9e54c9429d6877c -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:0ebb36f3cb96bceb9396807b2f8515f35a8e31a19cb08613942f7601a8846841 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:f2eb382349f2e489ff1267a9658e4fe3858800ac68e6a85567538ce914fee2c1 -->

While saving or sending, Ermis holds the current composition and temporarily disables edits; a failed operation restores editing. Sending and saving also wait for a selected contact or requested link upload to finish. Removing an account keeps drafts owned by other accounts, including their forwarded-message references. If the original account is unavailable, you can still edit and save the draft; remove the original attachment before sending. The optional Upload & Attach Link action sends your chosen file to file.io and needs enough private cache space for a temporary copy.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

## Layout and device contacts

Ermis keeps a lightly translucent background with its own contrasting mail surfaces, so wallpaper cannot make text fields or message cards disappear. Search stays at the top; the floating Compose button opens a full-screen editor. Reading also uses a full-screen page. Both pages scroll with large fonts and keep navigation/actions outside the scrolling message, with keyboard and system-bar insets.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:cabc37ad8a3edb487b5b36e87760e134c6c07bd644f467036ef5b07b53681bae -->

In Compose, tap the person icon beside To to choose an email address from Android contacts, including contacts from synchronized device accounts. Only the address selected by you is read; this picker does not require broad address-book access. Contacts without email addresses are not offered. Typed recipients remain available if the device has no compatible picker.

Open [Contacts](../contacts/) when you want to edit the device address book or review a new photo. Ermis can pick an address after you save the change to Android contacts.

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:67aee6b0b7ae33f78259e2f4d062d2a266763d578211ec9b931dd21a7c3407f8 -->

For an existing Google/microG account, open Mail accounts and select Google / microG sign-in again to grant consent anew. Expired OAuth credentials are invalidated and refreshed once during connection; password failures and sending are never automatically retried. Connection errors identify the IMAP or SMTP host and port without exposing credentials or raw server responses.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:34b1b692c57da0e83209483803aa37e74544ca80a94c0881b227dd28290e7330 -->

If you have not added the account to Android yet, use **Launcher Settings → Advanced → Google / microG sign-in**, then return to Ermis to grant access to mail.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

## Reply, forward and move

Reply uses Reply-To when available. Reply all additionally copies original To/Cc recipients, removes all configured sending identities, and deduplicates across To and Cc. Hidden recipients are never added. Forward opens a new composition with the message text and the original message attached as `forwarded-message.eml`, preserving its original attachments. The original is read with a 15 MB raw-byte limit before SMTP; its outer Bcc/Resent-Bcc headers are removed. Forward source metadata is retained in saved drafts, and UIDVALIDITY is checked before reading the source to avoid forwarding a different message after a server reset. The user may remove the original attachment before sending.

Move to folder chooses another existing folder within the same account and asks for confirmation. Archive, trash and spam shortcuts appear when a corresponding server folder is recognized; archive may use a recognized All Mail folder. There is no permanent-delete action. Native IMAP MOVE is preferred; fallback COPY must succeed before the source is flagged Deleted. UIDPLUS expunges only the selected message. Without UIDPLUS, the source remains flagged for deletion until the server or another client removes it; Ermis never broadly expunges unrelated messages. IMAP UIDs, validity and conversation grouping are scoped to account and folder.

## Local drafts

Use the Save icon in Compose to keep a draft in the encrypted local vault. The Drafts filter opens saved drafts for editing or deletion. Closing an edited composition asks whether to save, discard or continue editing. Drafts support incomplete recipient text, but sending validates every recipient and header. Up to 25 drafts are stored, with a 200 KB UTF-8 message-body limit and a 4 MB total draft budget; limits reject the operation instead of silently removing older work.

Draft attachments retain Android document-read permission. Providers that refuse persistent access may be used for immediate sending, but the draft cannot be saved with those attachments. If an attachment is removed or permission is revoked, sending fails before SMTP rather than sending an incomplete message. Drafts are local and are not yet synchronized to the Gmail Drafts folder. <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:10ce6771dff515e283ed4e0e0666d64fb59bffe16efd2dab95a5f97e8d8c4463 -->

Saving is explicit by default. In Compose, turn on **Drafts · Automatic** for the current draft to save edits to the encrypted local vault after a short pause. <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:528d0a74f016e313dcf1dd6a3887f3255a7d3d82aa19caf0cd0ec2aec71d63b9 -->

The composer shows when it is saving or saved. If saving fails, use Retry; for an attachment without continuing access, allow access again or remove it. After an interruption, open **Drafts** to recover the last completed save.

<!-- /coderabbit-ai-generated:v1 --> The existing draft limits and attachment requirements still apply. The last keystrokes may be lost if Android stops Ermis before the save finishes.

<!-- /coderabbit-ai-generated:v1 -->

## Gmail feature coverage

The current client is not feature-complete with Gmail. It has native multi-account inboxes, conversation grouping, stars, cached search, reply/send, attachments, local notes and periodic notifications. Editing multiple Gmail labels, whole-mailbox search, remote images and sender CSS, server-synchronized drafts, scheduled send, snooze and Gmail category/smart features still need implementation. Existing-folder browsing, safe move/archive/trash/spam, bounded recent server search, passive HTML, reply-all and original-message forwarding are implemented. Google/microG account access also depends on provider approval; the presence of microG alone does not guarantee mail scope access. These limitations must not be presented as completed Gmail parity.

Ermis messages can be marked unread from the message actions. The change is applied to the selected account, mailbox and UID on the IMAP server before updating the cache; unavailable messages cannot falsely appear updated.
