# Tags, lyrics and scrobbling

The tag editor, synchronized lyrics from LRCLIB, and scrobbling to Last.fm, Libre.fm and ListenBrainz. These are the
parts of Telos Music that write files or use the network. The library and the player are on
[Library and playback](./library-playback).

## Tag editor

<Badge type="warning" text="changes your files" /> Tap **Edit** in the full player to change the tags of the **current song**.

| Field | Stored as | Notes |
| --- | --- | --- |
| Title | `TITLE` | |
| Artist | `ARTIST` | Scrobbling needs title and artist |
| Album | `ALBUM` | |
| Album artist | `ALBUMARTIST` | |
| Genre | `GENRE` | |
| Year | `DATE` | |
| Track number | `TRACKNUMBER` | |
| **Change cover...** | Front cover picture | Pick a JPEG or PNG picture, it replaces the cover of the file |

### Steps

1. Play the song and open the full player, then tap **Edit**. The dialog "Edit tags" opens with the current values.
2. Change the fields. A field you empty **removes that tag** from the file.
3. Tap **Save**. On Android 11 and later the system first asks for permission to change that file.
4. Optionally use **Change cover...** and choose a picture. It is written to the file at once.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:e34f47b4568d28ff195eecc93ace1abfde5e6a1e375f77497f4f053086102499 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:4e18c258ae981cd3599a71fe8159ac824995446dec9d95450f56874f390e9616 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:89aa38925aef520f4b622b935e43fd489c8f31357e1318a5a6c743e2f7dfb080 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:00ac25ab6ec2b7e5e04c5f2b85ed962c319eb6b4b548ce97a83fed5dc79c8488 -->

Tag and cover edits remain attached to the song you opened in the editor, even if playback advances while the picker or permission prompt is open. If Music cannot read the file’s tags, it reports the error and does not open a partial editor. A missing backup location or an unreadable cover is reported as a failed save. Before editing, Music saves a private copy of the original audio. If a failed or interrupted edit cannot be verified as restored, Music offers that copy for export the next time it opens; the copy is removed after a successful export.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

### Details and limits

- The editor writes **to the audio file itself** through the TagLib library. Keep a backup of music you care about.
- It is intended for **MP3, FLAC, M4A and OGG** files. Other formats may fail with "Could not save the tags".
- The library list may need a moment, or a rescan by Android, before it shows the new tags.
- The cover replaces all existing pictures of the file with one "Front Cover".
- Reading and writing use the same permission: Android 11 and later ask per file, older versions use the storage
  permission.
- The editor does not change file names or folders.

## Lyrics

Tap **Lyrics** in the full player to replace the cover with the lyrics.

| Case | What you see |
| --- | --- |
| Synchronized lyrics found | The current line is highlighted in the theme colour and bold, and the list scrolls to keep it near the top |
| Only plain lyrics found | The text as a normal scrolling page |
| Nothing found | "No lyrics found" |

### How lookup works

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:50248872c6fcc2df089c486e0b7f1ceb490a38904bc2ef45d90ba83b88002568 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:f8e2f9f278894793f75b213b4c882ec6a781b40ee220b462f9a74f2bafa2b413 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:65de1b7661ce7fff2f3566e9231dd4894f51d20a4f0cdc540578c0fa40226406 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:63e80888e38468948e7a3a8c806fca317a451e133d9e17a1e902fc7232b118d5 -->

Music refreshes lyrics when the recording’s album or duration changes. A lookup that finishes after the queue is cleared cannot put old lyrics back on screen. Recordings with a vertical bar (`|`) in their artist, title or album use separate cache entries and may need one online lookup after updating. Concurrent lookups keep their cached results complete. The expanded lyrics sheet scrolls long plain lyrics and follows the current line when a new song starts.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

- Lyrics are looked up as soon as a song starts, not only when you tap **Lyrics**.
- The request uses title, artist, album and duration (in whole seconds) of the track, so correct tags give better
  results. A song without a title is skipped.
- The server is [LRCLIB](https://lrclib.net), an open database that needs no account or key. The request is
  `GET https://lrclib.net/api/get` with the user agent "Telos Launcher" and an 8 second timeout.
- A successful answer is cached on the device (in the app cache, one file per artist, title and album) so the song is
  asked for only once. A song with no result is **not** cached and is asked for again the next time.
- Timestamps in the `[mm:ss.xx]` form are read, also several stamps on one line. Lines are sorted by time.

### Tips

- Fix the title and artist tags with the tag editor if lyrics do not show.
- Lyrics need a network connection the first time. Clearing the Telos cache removes the cached lyrics.

## Scrobbling

Scrobbling reports what you listen to. Open the **Scrobbling** screen with the button (a gear icon) in the top bar of the
Music screen, from the overflow menu of Telos Radio, or from Settings > Comms > Tools. The screen has separate switches
**Scrobble music** (after an upgrade it is on only if a service was already active, otherwise off), **Scrobble YouTube Music**
(follows the music switch until you change it) and **Scrobble radio**
(off), a status line, and the queue with **Clear queue**. Nothing is sent until a service is signed in and switched on.
Track titles and artists go to the service you choose (opt-in network traffic). Redirects are not followed, and a
ListenBrainz server must use https (http only for a server in your own network).

| Service | What you enter | Notes |
| --- | --- | --- |
| [Last.fm](https://www.last.fm) | Your own API key and shared secret (free, from `last.fm/api/account/create`); **Sign in with browser** (set the Callback URL of your Last.fm API account to `telos-lastfm://callback`, shown in the app with a Copy button) or **Use password instead** with user name and password | The password is only used to sign in and is not stored. A session key is kept instead |
| [Libre.fm](https://libre.fm) | User name and password | Only an MD5 hash of the password is stored, because the protocol needs it |
| [ListenBrainz](https://listenbrainz.org) | User token from your profile page, optional server address | The server defaults to `https://api.listenbrainz.org`. Use your own server for self-hosted instances |

### Connect a service

1. Open the Scrobbling screen.
2. Fill in the block of the service and tap **Connect Last.fm**, **Connect Libre.fm** or **Save ListenBrainz**.
3. The status line says "Last.fm connected", "Libre.fm connected" or "ListenBrainz saved". A failure shows the
   reason, for example "login failed".
4. The block now says **Connected** and its switch can be turned on or off. **Not connected** keeps the switch off.

### What is sent and when

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:6b4c1bd096a2750219894249dc2b948bf56a032922031d37b68b846259298c62 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:d63576edc4ea78c5ea44ea3781f10af6da808640510b5d25014ad0804654a238 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:7e21aade27b7d18ab55a6b69ce3492f5f0783c29b025b0bfde807f6628b3dc99 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:3196e60f4da3ae6a043b87f574891403b69d9279c90debf4943171b4603c883e -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:b31f98731593560298efb0a623594620bc15da6c35071dc6471518d6ee469f9d -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:981277739f8c42c8838dd694ac7f8abfe80265f21261ea82ffb303c530fec65c -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:c35b63c7874240ad5d992037af61654cd2cbeccb902ec41c629989790d014337 -->

Music, YouTube Music and Radio count playback up to the moment it pauses, and use elapsed time so changes to the clock do not change the listening duration. Radio finishes a qualifying scrobble before replacing a track announcement or changing stations. Music and YouTube Music do not use the next track’s duration to qualify the previous track. Turning off a source stops new submissions from that source; an in-progress request may still finish. Existing queued entries can still retry when another enabled source plays. New offline entries retain their original player name on retry; older entries without that information keep the previous Music default. Clearing the offline queue during a retry prevents later queued entries from being sent; a request already in progress may still complete. New entries added during a retry stay in the queue. If stored queue data cannot be read, it is preserved and new scrobbles wait until it becomes readable. Clearing the queue deletes both the unreadable data and newer entries.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

| Event | Action |
| --- | --- |
| A song starts playing | A "now playing" message is sent once per song |
| **Half of the song or 4 minutes** have been played, whichever comes first | The scrobble is sent, once per song |
| Song shorter than 30 seconds | Never scrobbled |
| Song without title or artist tag | Never scrobbled |
| Pausing | Counting stops. The played time only grows while the song is playing |
| Skipping before the threshold | No scrobble |

The scrobble carries the artist, title, album, duration and the **time the song started** (computed from now minus
the time played).

### Telos Radio

With **Scrobble radio** on, the current track of a station is reported when the stream announces it (ICY `StreamTitle` or
the stream's artist and title; "Artist - Title" is split). "Now playing" is sent when a track starts and the scrobble after
**60 seconds** of listening. Empty titles, titles equal to the station name and titles without an artist are ignored, and the
same track is not scrobbled twice within 10 minutes. Stations that do not announce the track never scrobble. Libre.fm
receives radio scrobbles with source `R` and no length.

### Offline queue

- If a scrobble cannot be sent (for example no network), it is kept in a queue of up to **500** entries.
- The queue is sent with the **next successful scrobble**, before the new one, in order. It is not retried on a
  schedule or when the network comes back.
- Each service can be switched on or off separately. A switched-off or disconnected service keeps its queued
  scrobbles until it is switched on again.

### Where scrobbling runs

The tracker lives in the player service. It checks every 5 seconds while a song is playing and works with the
screen off.

### Settings and storage

| Setting | Where | Default | Effect |
| --- | --- | --- | --- |
| Last.fm on or off | Scrobbling screen | off | Sends to Last.fm |
| Libre.fm on or off | Scrobbling screen | off | Sends to Libre.fm (`turtle.libre.fm`) |
| ListenBrainz on or off | Scrobbling screen | off | Sends to the ListenBrainz server |
| ListenBrainz server | Scrobbling screen | `https://api.listenbrainz.org` | Trailing slashes are removed |

Secrets (shared secret, session key, password hash, token) are stored **encrypted with a Keystore key** on the
device. The queue and the other fields are kept in the app's private preferences.

## Privacy

| Feature | Server | Data sent |
| --- | --- | --- |
| Lyrics | `lrclib.net` | Title, artist, album, duration |
| Last.fm | `ws.audioscrobbler.com` | Artist, title, album, duration, time, your session |
| Libre.fm | `turtle.libre.fm` | The same, your user name and a hash |
| ListenBrainz | Your chosen server | The same, with your token |

Nothing is sent when no service is connected and switched on.

## Limitations

- Only Last.fm, Libre.fm and ListenBrainz. No love, no history view, no import of old scrobbles.
- Scrobbles are not retried by time, only with the next scrobble.
- The tag editor needs a supported format and write permission.
- Lyrics depend on LRCLIB and are not editable.
- No "now playing" retry; if it fails it is skipped.

## Troubleshooting

| Problem | What to check |
| --- | --- |
| Scrobbles do not arrive | Open the dialog and check that it says "Connected" and the switch is on. For Last.fm use your own key and secret |
| "login failed" | Wrong user name or password, or a wrong API key or secret |
| ListenBrainz does not accept the token | Copy it again from `listenbrainz.org/profile` and check the server address |
| A song never scrobbles | It is shorter than 30 seconds, or its title or artist tag is empty |
| Tags cannot be saved | Accept the system permission prompt, and check that the format is supported |
| "Could not save the tags" | The format is not supported by the tag library, or write permission was denied |
| No lyrics | Check the title and artist tags and your network connection |
| Lyrics line is out of sync | The lyrics are for another version of the song. Nothing can be adjusted in the app |

### Last.fm browser sign-in

Last.fm opens in the browser, you log in and approve there, and you return to Telos; only the session key and the user name are stored (encrypted), the password is never seen. Last.fm sends no verification value back, so the answer is accepted only within 10 minutes of tapping the button, and only once. During that window another app could send a forged callback; it could only link a token that was authorized for your own API key.
