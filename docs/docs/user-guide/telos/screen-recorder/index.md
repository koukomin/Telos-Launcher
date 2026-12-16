# Telos Screen Recorder

![Telos Screen Recorder](https://raw.githubusercontent.com/koukomin/Telos-Launcher/main/docs/public/img/telos-development-28-screen-recorder.webp)


Records the screen to a video, with the microphone if you want, and keeps the recordings in `Movies/Telos`.

::: tip At a glance
Resolution up to the size of the screen, 30 or 60 frames per second, three qualities, microphone, a countdown,
touch dots, pause and resume from the notification, and a stop when the screen turns off.
:::

## What it is

Telos Screen Recorder is a [virtual app](../#how-the-built-in-apps-work), part of the launcher. It uses Android's
screen capture (MediaProjection), so Android asks for permission **every time** a recording starts and shows its own
recording indicator. Nothing is uploaded.

## Recording

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:26540c4127312f042e9e7c98a226d3f81a3d3e66ebfc447f870449ae7e6f7bc4 -->

1. Open **Telos Screen Recorder** and tap the red button, or use the **Screen recorder** tool of the
   [floating launcher](../launcher/desktop-and-overlays#floating-launcher) to start it over any app.
2. Allow the screen capture in Android's dialog. If you turned on the microphone, Android also asks for the
   microphone permission once.
3. After the countdown the recording starts. A notification with a timer shows it, with **Pause** and **Stop**. The
   same buttons are on the screen of the app.
4. The video is saved to `Movies/Telos` (Android 10 and newer, in the phone's own movies folder of the app on older
   versions) and listed in the app. Tap it to play it in [Telos Video](../video/). If Telos Video is unavailable, Android
   handles playback as usual. The menu of a recording shares or deletes it. Long-press a recording to select it, tap additional recordings, then use **Share** to send
   the selected videos together. Shared videos are staged through the launcher's private share cache with temporary
   read access for the receiving app.

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:ea263e6b84e0e3d9aaf8fe3dbb89fb3995e5bd6b96731efde4d3c56a8b16cc41 -->

Starting the recording from the floating launcher while a recording runs stops it.

You can stop recording through Android’s capture controls as well. Telos keeps the video after the recorder finishes writing it and Android makes it available. If that fails, Telos discards the incomplete file. Canceling during the countdown creates no video.

<!-- /coderabbit-ai-generated:v1 -->

## Settings

| Setting | Default | What it does |
| --- | --- | --- |
| Resolution | 1080p | Screen resolution, 1080p, 720p or 480p. The number is the short side of a picture in the 16:9 format of a TV, so 1080p is 1920 pixels on the long side. A smaller screen is never enlarged |
| Frame rate | 30 fps | 30 or 60 frames per second (60 doubles the data rate) |
| Quality | Balanced | Compact (4 Mbit/s), Balanced (8 Mbit/s), High (16 Mbit/s) for 30 fps |
| Record the microphone | Off | Adds your voice. Sound that the phone plays cannot be recorded yet |
| Show touches | Off | Shows a dot where the screen is touched while recording. It changes a system setting, so Android asks for the permission to change system settings, and the old value is restored afterwards |
| Countdown | 3 s | None, 3 or 5 seconds before the recording starts |
| Stop when the screen turns off | On | Keeps the recording from running with the screen off |

## Limitations

- **No system sound.** Only the microphone can be recorded. Recording what the phone plays would need its own
  encoder pipeline, which is not built.
- Content that apps protect (some video apps, banking apps) is recorded black. That is Android's rule.
- There is no Live Alert or Dynamic Island entry for a running recording.
- No editing, trimming or GIF export.
