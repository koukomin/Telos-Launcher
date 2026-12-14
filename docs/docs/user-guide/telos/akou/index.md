# Akou — music recognition

![Telos Akou](https://raw.githubusercontent.com/koukomin/Telos-Launcher/main/docs/public/img/telos-development-20-akou.webp)


<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:af7244d5f03afe4483162623f8a287ebdbd5ffc8a2b42574db6c6da61831687c -->

Tap the large microphone and grant microphone permission. While Akou is listening, the disc pulses and the screen says it is listening. It records for ten seconds only while this screen is open, computes a Shazam-compatible audio fingerprint on the phone, then asks Shazam to match that fingerprint. No account or API key is needed. The original microphone audio is never uploaded and is cleared from memory after the attempt. Leaving the screen cancels listening or the pending request. Tap the listening control again to cancel. If the microphone stops delivering audio, Akou stops waiting and reports a failure.

<!-- /coderabbit-ai-generated:v1 -->

Open Άκου’s settings menu and enable **Listen automatically when opened** to request one sample each time the screen is entered. It is off by default. Grant microphone access once using **Record and recognize**; automatic entry does not repeatedly prompt after a denial. The setting applies on the next entry. Rotation and ordinary redraws do not request a second sample, and leaving still cancels the current work.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:19b4ab52f709dc51cf9fbbeaf46fe90bd57a52e9b25c541c8eee8e8ccfa7a9ff -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:d4a776690fb9e89c7f81c7aac59975b3f6a87f9ec6c645f21ea99b2d452516d9 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:bb70be88a96590d602fbf9cfecac5d201767fb8e79d4d4bac05fcc57b191181e -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:1a88e893f6eaeec05be4b0e4b87ba2326cb3a0a463b1b8ef09fdbb767f62f8e3 -->

A successful match shows cover art, title, artist, album and release year when available. The history button opens the full list; tap an entry to search for a matching YouTube Music result and play it in Akou. The in-app player identifies the result and provides playback controls. Search results can differ from the recognized recording. Background artwork updates preserve new, deleted and cleared history entries. A song search continues through screen rotation and cancels when you leave Akou. Listening labels and icons adapt to light and dark themes.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:47b12726b23607a6dd167b2aa4396de44450d10b26f125888d67b1f86c6ce8a0 -->

Use **Find in YouTube Music** to open the resolved track, or the search if no track has resolved, in YouTube Music. Share the track link from Akou.

<!-- /coderabbit-ai-generated:v1 -->

Long-press a history card for these actions or to delete it; clear all history from the menu.

<!-- /coderabbit-ai-generated:v1 -->

Quiet recordings, unsupported microphones, missing connectivity, rate limits and unknown songs produce an error or no match, never a sample song. Recognition needs Internet access; the unofficial third-party endpoint can change or become unavailable. There is no continuous background listening.

Fingerprinting is based on Audile and SongRec through InterTune's GPL-3.0 Kotlin port. See `THIRD_PARTY_NOTICES.md` for source revisions and test-audio attribution.

The regression suite compares all 488 peaks of an attributed Audile reference recording: counts, timestamps and frequencies match exactly. Magnitudes allow one integer quantization unit because the Kotlin and Rust FFTs order floating point operations differently (487 of 488 magnitudes match exactly in this fixture). The reference signature container separately round-trips byte for byte.
