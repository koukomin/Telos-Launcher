# Akou — music recognition

![Telos Akou](https://raw.githubusercontent.com/koukomin/Telos-Launcher/main/docs/public/img/telos-development-20-akou.webp)


Tap the large microphone and grant microphone permission. While Akou is listening, the disc pulses and the screen says it is listening. It records for ten seconds only while this screen is open, computes a Shazam-compatible audio fingerprint on the phone, then asks Shazam to match that fingerprint. No account or API key is needed. The original microphone audio is never uploaded and is cleared from memory after the attempt. Leaving the screen cancels listening or the pending request.

Open Άκου’s settings menu and enable **Listen automatically when opened** to request one sample each time the screen is entered. It is off by default. Grant microphone access once using **Record and recognize**; automatic entry does not repeatedly prompt after a denial. The setting applies on the next entry. Rotation and ordinary redraws do not request a second sample, and leaving still cancels the current work.

A successful match shows cover art, title, artist, album and release year when those fields are available. Existing history entries without art are filled from iTunes Search. Long-press a history card for YouTube Music, share, or delete that song. Clear all history from the three-dot menu. **Find in YouTube Music** (or a tap on the card) searches YouTube Music, warms the first audio stream, then opens the official **YouTube Music** app when it is installed, otherwise Telos YouTube Music, with the query already filled.

Quiet recordings, unsupported microphones, missing connectivity, rate limits and unknown songs produce an error or no match, never a sample song. Recognition needs Internet access; the unofficial third-party endpoint can change or become unavailable. There is no continuous background listening.

Fingerprinting is based on Audile and SongRec through InterTune's GPL-3.0 Kotlin port. See `THIRD_PARTY_NOTICES.md` for source revisions and test-audio attribution.

The regression suite compares all 488 peaks of an attributed Audile reference recording: counts, timestamps and frequencies match exactly. Magnitudes allow one integer quantization unit because the Kotlin and Rust FFTs order floating point operations differently (487 of 488 magnitudes match exactly in this fixture). The reference signature container separately round-trips byte for byte.
