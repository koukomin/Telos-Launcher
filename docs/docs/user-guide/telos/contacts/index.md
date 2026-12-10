<!-- coderabbit-ai-generated:v1 -->

# Contacts

Open **Contacts** from the Telos drawer, launcher search, or Telos Store. It has its own icon and Android Recents entry. Its address book is the one used by [Phone](../phone/), with the accounts already synchronized to the device.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:a3edd50f4f54888b196915203e138a91cbd392611f4f717958ebf7dae4b7c1b0 -->

| Action | Where to find it |
| --- | --- |
| Search, favorites, or accounts | Use the search bar, star, or account filter on the list. Tap a contact to open its details. |
| Add, edit, or delete | Use the add button, or open a contact to edit it with Android's contact editor. Deletion asks for confirmation. |
| Groups and duplicates | Open **More** to view existing groups or review and merge duplicate contacts. Contacts respects Phone’s hide and unlock settings. |
| Move address book data | **More → Import vCard** reads a file you select. **More → Export** writes the contacts allowed by the privacy filter, including their names, phone numbers, and email addresses. |
| Password protection | Go to **More → Settings → Password Protection**. The lock is shared with the Contacts tab in Phone. |

<!-- /coderabbit-ai-generated:v1 -->

## Look up a contact online

Open the contact and select **More → Search online**. Review or edit the query, then open Google web search, image search, or search results narrowed to LinkedIn, Facebook, or Instagram. Only the query you submit goes to the browser. Check that you found the right person before saving anything.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:10af36b9a193b61b121e5dc658d5ac5ab5ef1f8f40c37a22e2b8068a0f283f1e -->

You can use **Edit** to fill in a missing field through Android's contact editor. For a photo, save the image to your device, choose it in Contacts, review the preview, and tap **Save**. Use Android's contact editor for contacts linked across accounts or if the account provider won't accept a photo update.

### Match by email with Gravatar

In **More → Search online**, tap the Gravatar action for a specific email address. Telos sends a SHA-256 hash of that address to [Gravatar’s public profile API](https://docs.gravatar.com/api/profiles/). The lookup happens only after you tap. A matching hash points to the public profile registered for that primary email address, so people with the same name do not get matched automatically. A missing result does not rule out a profile under a different email address.

Review the displayed profile before saving. Telos can add a profile link and work details only when the corresponding contact records are missing. An avatar can be previewed and saved when the contact has no photo. Existing values stay intact. For a contact linked across accounts, use Android’s contact editor to choose the right account. A contact’s synced account may propagate approved changes to its other devices.

Telos does not bulk upload the address book or match Google and social profiles automatically. Google Contacts web features, label editing, recovery from Trash, and full-field vCard transfer are not part of this update.

<!-- /coderabbit-ai-generated:v1 -->

## How Ermis reads contacts

Ermis opens Android's email contact picker. It receives permission to read only the email row you select and adds that address to the message draft. Contacts needs broader permission to show the full device address book. The apps read from the same Android Contacts Provider.
