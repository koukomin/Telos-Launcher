# Keyboard

Telos Keyboard is an Android input method inside the Telos APK. Opening its settings does not itself make it the active keyboard.

1. Open Keyboard in Telos and tap **Open input settings**.
2. Enable **Telos Keyboard** in Android’s on-screen keyboard list.
3. Return to Telos and tap **Choose keyboard**, then select Telos Keyboard in Android’s chooser.
4. Focus a normal text field to open it. The language key switches Greek and English; numeric editors open the number layout.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:92c72b56994f0cebae67e8c83632b329e5d107e41922e5a87726d252e56cc979 -->

**Look:** Keyboard settings include accent color, overall keyboard size, key height and key text size. Changes apply the next time the IME window opens. Use the emoji key to browse emoji by category.

<!-- /coderabbit-ai-generated:v1 -->

Keys sit **above** the navigation/gesture bar; the panel color fills that bar. Suggestions use the system user dictionary when Android allows it, then Telos’ Greek and English lists. Swipe follows the keys the finger actually crosses.

Telos does **not** read Gboard’s private dictionary files. It can use the device spell checker / user dictionary APIs when the user has enabled them, and later Hunspell wordlists (LibreOffice/`el`/`en`) downloaded into Telos’ own storage.

Password/PIN and no-learning editors enforce private input independently of the manual incognito preference. Transient word and clipboard state clears when editors change. Such private input does not populate the suggestion buffer.

The IME keeps its own opaque input surface while using the launcher’s colors and typography. It displays an immediate Material fallback while theme preferences load and does not load wallpaper blur for the input window.

Validation on the affected OnePlus/Android 17 device remains outstanding.

## 100% Offline Voice Typing

Telos Keyboard includes built-in 100% offline, on-device voice typing powered by lightweight downloadable speech-to-text models:

- **Zero Base-APK Bloat:** Models are downloaded on demand into app storage (`stt_models/<langCode>/`) with SHA-256 integrity verification and atomic `.tmp` extraction.
- **Privacy & F-Droid Compliance:** No Google Play Services or network connections are used during speech recognition. Inference runs 100% locally on device.
- **Universal Language Support:** Supports all 35+ Telos Launcher languages. Auto-suggests downloading the model matching your active keyboard language upon tapping the microphone icon.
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
