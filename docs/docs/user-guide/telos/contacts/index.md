<!-- coderabbit-ai-generated:v1 -->

# Contacts

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:e6a592816f69425b3eb3fbdebfafa5579c6b615b02366744a6fb4471efd54f6e -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:68d2b31f0cf75998b013eea103de662ae26fd5b41cc87876677e271811a47e3f -->

Open **Contacts** (**Επαφές** in Greek) from the Telos drawer, launcher search, or Telos Store. It has its own icon and Android Recents entry. <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:5741723ee793747711c20243cf456e7df70e82c042f811d40a848932ac20f86f -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:3f926dd42f5d9594ed8c53d1a2daf5ebb30e6037e409b27f0767abedf387265f -->

Contacts shares its address book with [Phone](../phone/). The account filter applies to the list, search results and favorites strip. Select **All accounts** to show contacts from every account again.

Use the list control to choose Compact or Comfort spacing, and the star to pin frequently used actions. Standalone Contacts and the Phone tab remember these choices separately.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:29d19338d429f0ea5a081cecdfd5f5cd35287f9445f8cd35b75f1198b8cb74cb -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:07c206146c8c96c0637e24b6c2a6c3888f27e7fef2d9a53da34b064bed1a12ba -->

Use **More → Google / microG sign-in** to open Android’s account setup. Enable Contacts sync for that account if your installed provider offers it. Telos reads the contacts Android has synchronized after you grant Contacts permission; it does not request a separate Google People API token. If Contacts access is denied, the permission screen can open Android app settings.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:b0b5582a94c86d2063172238c561c25c96e86bed494223a3edcefa0a9da3e72d -->

| Action | Where to find it |
| --- | --- |
| Search, favorites, or accounts | Use the search bar, star, or account filter on the list. Tap a contact to open its details. |
| Add and edit | Use the add button, or open a contact to edit it with Android's contact editor. |
| Groups and duplicates | Open **More → Groups** to create, rename, or delete writable labels and add or remove members. A group can only contain contacts with a writable record in the same account. Deleting a label leaves the contacts in the address book. Use **Duplicate contacts** to review and merge matches. |
| Move address book data | **More → Import vCard** reads a selected file. **More → Export** uses Android's vCard exporter for the contacts allowed by the privacy filter. |
| Recover a deleted contact | Open **More → Trash** for eligible device contacts or the Google Contacts Trash link. |
| Password protection | Go to **More → Settings → Password Protection**. The lock is shared with the Contacts tab in Phone. |

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:7e9ddc8f8e58e93327b966af90278102662dea29df23955345894590ff1df39f -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:deb589f7bf8b645fc255e1d0b544624937bbb445248027d720eedf142c8a4d49 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:1b7cb4f14974bb90eeb4b1d8aa64b98ff297d0b82b2483597585108da678e2f8 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:56aed8cd7c9a0af747bd4983ba748f0d7368d29f038c3bc6058dcb78ea0c96ad -->

The contact ringtone picker supports Silent, Default, and individual ringtones. Merging duplicate contacts links their Android records and retains their fields and accounts. Label changes are rejected if the membership changes during the operation or includes read-only records; refresh and try again.

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:17a904f9b47f4f7352bd3e4cf930a71f6b3fee69bb53a7caeedd8d29e44721c3 -->

Moving a contact to an existing writable contacts account is available for a single writable contact with standard fields. Contacts with photos, labels, linked records, provider-specific fields, or read-only data are left in place; use the account provider’s contacts app to move them.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

### vCard and recovery

<!-- /coderabbit-ai-generated:v1 -->

vCard import creates device contacts. It handles names, typed phone numbers and email addresses, postal addresses, work details, notes, birthdays, anniversaries, nicknames, websites, and bounded embedded photos. It does not download images referenced by a vCard URL. Source account IDs, label memberships, and arbitrary app-specific fields do not round-trip. Export uses the fields the Android provider supplies.

When you move an eligible device-only contact to Trash from Contacts, Telos first saves an encrypted vCard copy in app storage excluded from backup. Restore creates a new device contact from that copy; it does not recreate the previous ID, linked records, or label memberships. Entries expire after 30 days and are cleared on a later visit, or you can delete them permanently. Telos uses the contact privacy filter in Trash too. For deleted Google account contacts, open **Google Contacts** from this screen and sign in to the original account in your browser. [Google Contacts recovery instructions](https://support.google.com/contacts/answer/7280886).

<!-- /coderabbit-ai-generated:v1 -->

## Look up a contact online

Open the contact and select **More → Search online**. Review or edit the query, then open Google web search, image search, or search results narrowed to LinkedIn, Facebook, or Instagram. Only the query you submit goes to the browser. Check that you found the right person before saving anything.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:10af36b9a193b61b121e5dc658d5ac5ab5ef1f8f40c37a22e2b8068a0f283f1e -->

You can use **Edit** to fill in a missing field through Android's contact editor. For a photo, save the image to your device, choose it in Contacts, review the preview, and tap **Save**. Use Android's contact editor for contacts linked across accounts or if the account provider won't accept a photo update.

### Match by email with Gravatar

In **More → Search online**, tap the Gravatar action for a specific email address. Telos sends a SHA-256 hash of that address to [Gravatar’s public profile API](https://docs.gravatar.com/api/profiles/). The lookup happens only after you tap. A matching hash points to the public profile registered for that primary email address, so people with the same name do not get matched automatically. A missing result does not rule out a profile under a different email address.

Review the displayed profile before saving. Telos can add a profile link and work details only when the corresponding contact records are missing. An avatar can be previewed and saved when the contact has no photo. Existing values stay intact. For a contact linked across accounts, use Android’s contact editor to choose the right account. A contact’s synced account may propagate approved changes to its other devices.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:5df38c34d4b9e1366ada5a3c4f96d38f292168673eb1a106126a7d0086e22618 -->

Telos does not bulk upload the address book or match people automatically across Google and social networks. The official Google Contacts website handles Google account recovery. Telos does not mirror every Google account or web feature.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

## How Ermis reads contacts

Ermis opens Android's email contact picker. It receives permission to read only the email row you select and adds that address to the message draft. Contacts needs broader permission to show the full device address book. The apps read from the same Android Contacts Provider.
