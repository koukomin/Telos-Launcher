<!-- coderabbit-ai-generated:v1 -->

# Local media compatibility tests

Regenerate the synthetic media files from the repo root with `tools/media/generate-compatibility-fixtures.sh`. It uses FFmpeg and takes no network input. The assets are shipped only in the test APK.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:815ee82c60eaf3923cf6842604bdcbcb109635dbc58456a8eae701d3f59839a3 -->

| Sample | What the test checks |
| --- | --- |
| MP4 with H.264 and AAC, Greek SRT | A decoded video frame, playback after seeking, and a decoded Greek cue |
| WebM with VP8 and Vorbis | A decoded video frame and playback after seeking |
| FLAC | Audio playback after seeking |
| AVI with MPEG-4 and MP3; ASF with WMV2 and WMA | Logs codec, container, or seek gaps on the test device. These are probes; a green run does not assert support. |

<!-- /coderabbit-ai-generated:v1 -->

Compile with `./gradlew :app:ui:compileDefaultDebugAndroidTestKotlin`. To run on an attached Android test device, use `./gradlew :app:ui:connectedDefaultDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=de.mm20.launcher2.ui.media.video.LocalMediaCompatibilityTest`. Run `adb logcat -d -s TelosMediaCompat:I` to see legacy probe results.

For a UI check, open the ASF sample from local storage. If the built-in player reports an error, **Open with** should show Android's chooser with the built-in player excluded. Your device may support the file and play it directly. Confirm that the chooser action does not appear for a failed stream.
