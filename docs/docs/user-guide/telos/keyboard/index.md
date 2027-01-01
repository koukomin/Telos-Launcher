# Keyboard

Telos Keyboard is an Android input method inside the Telos APK. Opening its settings does not itself make it the active keyboard.

1. Open Keyboard in Telos and tap **Open input settings**.
2. Enable **Telos Keyboard** in Android’s on-screen keyboard list.
3. Return to Telos and tap **Choose keyboard**, then select Telos Keyboard in Android’s chooser.
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:0cef49b1e6549a5662c8ded11046e4b1937a17e95455d110771867ecbe9851f2 -->

4. Focus a text field. Open the language list in Telos Keyboard settings or long-press the globe key. Tap the globe to switch between the current and previous layouts. Numeric editors open the number layout.

Telos includes direct typing layouts for 47 locale entries. The Chinese, Japanese, and Korean entries open Android's keyboard chooser so you can select an installed input method with composition support.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:98eb7f9b7a3a6580ed589af688fd6dec2ed29dfadf1398da5be1d75951f84d40 -->

Long-press a letter for accent variants. On layouts with extra letters, tap the ellipsis to see those keys. The spacebar shows the active language; drag it sideways to move the cursor. Tap a suggestion to replace the current word, then tap Backspace immediately to undo. The grid button switches between tools and suggestions; the microphone stays at the right. Long-press the comma or tap the emoji tool to open the category picker.

In **Keyboard → Look → Theme**, choose **System default**, **Light**, **Dark**, or **Telos**. System default follows Android's light or dark setting. The first three choices use Android's dynamic palette where available; Telos uses the launcher colors. Keyboard size, key height, text size, number row, key outlines and symbol hints remain adjustable. Keys sit above the navigation bar.

Greek and English have Telos wordlists; other layouts can use entries from Android's user dictionary where Android grants access. Swipe follows the keys the finger actually crosses.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

Telos does **not** read Gboard’s private dictionary files. It can use the device spell checker / user dictionary APIs when the user has enabled them, and later Hunspell wordlists (LibreOffice/`el`/`en`) downloaded into Telos’ own storage.

Hold Backspace on the letter, symbol or number layout to delete repeatedly. Deletion accelerates until you release the key.

Password/PIN and no-learning editors enforce private input independently of the manual incognito preference. Private input never populates the suggestion buffer or captures clipboard history. The clipboard panel can pin or remove items during the active editor session; nothing from that session is saved to disk, and the history clears when the keyboard closes or the editor changes.

The IME keeps its own opaque input surface while using the launcher’s colors and typography. It displays an immediate Material fallback while theme preferences load and does not load wallpaper blur for the input window.

Validation on the affected OnePlus/Android 17 device remains outstanding.

## 100% Offline Voice Typing

Telos Keyboard includes built-in 100% offline, on-device voice typing powered by lightweight downloadable speech-to-text models:

- **Zero Base-APK Bloat:** Models are downloaded on demand into app storage (`stt_models/<langCode>/`) with SHA-256 integrity verification and atomic `.tmp` extraction.
- **Privacy & F-Droid Compliance:** No Google Play Services or network connections are used during speech recognition. Inference runs 100% locally on device.
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:69ea549f3145599f0c24d7ed0c42705369d07737cc1543b88e758ab121a490c2 -->

- **Language availability:** Offline voice typing uses the model for the active layout when installed. Available downloads are listed in Keyboard settings. Other layouts can use Android's speech recognizer when available, except in private fields.

<!-- /coderabbit-ai-generated:v1 -->
- **Incognito & Private Mode Guard:** In incognito or private text fields, speech recognition runs strictly in RAM without writing audio buffers, transcripts, or learned words to disk.
- **Cyber-Tech Voice HUD:** Displays live language badges (`EL`, `EN`, `DE`, etc.), real-time partial text composition, and a 1-tap stop/cancel button.

## KeePassTL credentials

Open a KDBX file in KeePassTL once to give Telos Keyboard read access to that
vault. In the vault, bind an entry to an Android app using a custom
`AndroidPackage` field or an `androidapp://com.example.app` URL. Keep KeePass
password protection enabled on the password field. The keyboard only offers
credentials to the matching Android package. A website URL by itself does not
authorize the browser to receive credentials.

Tap **Unlock KeePassTL** on a matching type of input field, authenticate with
your device, and enter the database password. Tap the account to fill the
focused field. Telos locks the keyboard session after two minutes or when the
screen turns off. The OTP setting remains separate and can offer a verification
code on fields that identify themselves as code inputs.
