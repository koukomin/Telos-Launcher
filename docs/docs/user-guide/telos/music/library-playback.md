# Library and playback

How the music library is built and searched, how tapping a track makes a queue, and every control of the mini player,
the full player, the notification and the sleep timer. Lyrics, tags and scrobbling are on
[Tags, lyrics and scrobbling](./tags-lyrics-scrobbling).

## Library

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:23b7c887f34adba247763cff2bbbf35d11a50d725aa9ae7eb7418274c3739bd6 -->

The library is read from Android's media library: every audio file that is marked as music and has a duration above
zero, sorted by title without regard to case.

| Tab | What you see |
| --- | --- |
| **Songs** | Every track, sorted by title, with its duration |
| **Albums** | Cover grid. The card title is the album and the subtitle the artist. Open an album to see its tracks in track-number order |
| **Artists** | Artists with a song count ("N songs"). Open one to see all their tracks by title |
| **Playlists** | Saved lists of local songs |

- Tracks without an album or artist are grouped under "Unknown album" and "Unknown artist". The artist value
  `<unknown>` that Android uses is treated as empty.
- Albums are grouped by the album id of the media library, so two albums with the same name by different artists
  stay separate.
- The back arrow, or Android's Back, leaves an album or artist view first, then closes the full player, then leaves
  Telos Music.
- Cover art comes from the file (or from the media library's album art).
- The library loads when the screen opens. To pick up new files, leave and reopen the screen after Android has
  scanned them.

### Search

The field "Search music" filters title, artist and album at once. It filters playlist names in the Playlists library and searches songs after you open a playlist.

| Property | Behavior |
| --- | --- |
| Case and accents | Ignored. Greek text matches without stress marks and without regard to final sigma |
| Scope | The current tab or playlist. Album and artist results come from matching tracks. |
| Clear | The X button in the field |

## Starting playback

Tap a track. The **list you tapped in becomes the play queue**, and playback starts at that track.

| Where you tap | Queue |
| --- | --- |
| Songs tab | All songs of the current (filtered) list |
| Inside an album | The album's tracks in track order |
| Inside an artist | The artist's tracks by title |
| Inside a playlist | Its available songs in the order you saved |

The queue, the position, shuffle and repeat are saved, so playback comes back paused where you left it after the player stops. There is no "play next" or "add to queue". To change the queue, start again from a different list.

### Saved playlists

Open **Playlists** and choose **New playlist**. Give it a name, select songs and tap **Save**. The selection follows the order in which you add the songs. In the editor, tap the selection count to remove songs or move them up and down before saving.

You can open a playlist to play it in its saved order, shuffle it, edit it or delete it. Deleting a playlist leaves your audio files intact. If Android no longer lists a song in your library, playback skips it and the editor keeps its place so it can return when the song is available.

Playlists are stored on this device and are separate from your YouTube Music library.

<!-- /coderabbit-ai-generated:v1 -->

## The mini player

Shown at the bottom while something is loaded. It has the title, the artist, the cover, play or pause and next.
Tap the bar to open the full player. Music and Radio each show one mini player on their own page;
the Media Hub’s shared bar is used when you browse other sections, without duplicating the local bar.

The home-screen music area also recognizes Telos’ built-in media sessions, alongside external
players such as Poweramp. It shows the current title and artist/station with the session’s available
transport controls. Notification access and the existing home music-display settings still apply;
an explicit player exclusion is respected. An actively playing session takes priority over newer
notifications from paused players. Tapping a Music/Radio session opens the matching Media section.
Built-in Music, Radio, TV and YouTube use separate notification IDs so one service cannot replace
or cancel another service’s media notification.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:d18313622c6616e8490796bd188ad4d99957b4c8443f00682e6929d217f59557 -->

## The full player

Tap the settings icon for **Audio effects**. Speed and pitch change independently from 50% to 200%. Changes take effect as you drag. Set both to 100% for normal playback.

<!-- /coderabbit-ai-generated:v1 -->

| Control | Behavior |
| --- | --- |
| Cover | Large cover art. **Lyrics** replaces it with the lyrics. A placeholder is shown when there is no art |
| Progress bar | Drag to seek. The elapsed time and the duration are shown |
| Previous, Next | Skip within the queue |
| Play or pause | Toggles playback |
| Shuffle | Random order of the queue. The icon is highlighted when it is on |
| Repeat | Cycles through off, repeat all and repeat one |
| Lyrics | Shows or hides lyrics, see [Lyrics](./tags-lyrics-scrobbling#lyrics) |
| Sleep | The sleep timer, below. The button shows "Sleep" with a check mark while a timer runs |
| Edit | Opens the [tag editor](./tags-lyrics-scrobbling#tag-editor) for the current song |
| Close | Returns to the library |

### Sleep timer

Tap **Sleep** and choose "Stop in 15, 30, 45, 60 or 90 minutes", or **Turn timer off**. When the time is up, playback
is **paused**; nothing is closed or deleted. Starting a new timer replaces the previous one. The timer runs in the
launcher process together with the player service.

## System integration

| Surface | Behavior |
| --- | --- |
| Notification | Title, artist, cover and the play, pause, previous and next buttons, created by the media session |
| Lock screen | The same controls and a seek bar |
| Headset buttons | Play, pause, next, previous |
| Becoming noisy | Playback pauses when headphones are unplugged or a Bluetooth device disconnects |
| Audio focus | Other apps' audio (a call, a video) pauses or ducks the music and it resumes afterwards |
| Launcher media control | The launcher's [media control](../../integrations/mediacontrol) widget and the Music widget show and control it |
| Background | The service keeps playing with the screen off and stops by itself when nothing is playing |

Android 13 and later ask for the notification permission when Music opens.

## Performance and storage

- The queue holds media items for the tracks you started from. A very large library is loaded in one go.
- No audio is copied or converted. Files are streamed from the media library.
- The player needs no network. Lyrics and scrobbling use it separately.

## Settings summary

| Setting | Where | Default | Effect |
| --- | --- | --- | --- |
| Shuffle | Full player | off | Randomizes the queue |
| Repeat | Full player | off | Off, all, one |
| Sleep timer | Full player | off | 15, 30, 45, 60, 90 minutes |
| Allow access | Library | not granted | Reads the music library |

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:6536c216c942b4e27e9f4a7556db660bf117cfd9eb8e19ee826cc9b5e600de1a -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:aaa26d23e7d8b76b67837885ac3081d66d69843e1f21beb03da852625bea1403 -->

## Limitations

- No queue editing, no crossfade, no equalizer, no gapless settings, no folder view.
- The library only shows music indexed by Android. The hidden-file setting can include hidden tracks already in the index, but it cannot make Android scan a folder marked with `.nomedia`.
- No sorting options: songs by title, albums by name and artists by name.
- Music saves up to 1,000 queue entries. For longer queues it saves a section that includes the current song. When the service restarts, the restored queue is paused.
- Playback uses Media3 / ExoPlayer with official NextLib FFmpeg software decoders when the phone has no decoder.

<!-- /coderabbit-ai-generated:v1 -->

## Troubleshooting

| Problem | What to check |
| --- | --- |
| "No music found on this device" | Files must be indexed as music. Restart the phone or trigger a media scan with a file manager |
| A song is missing | Check the folder and hidden-file filters. Android must list the file as music with a duration greater than zero |
| A song will not play | The codec is not supported. Try another file. NextLib covers extra audio such as AC3 |
| Playback stops by itself | The sleep timer ran out, or Android stopped the service in battery saver |
| Controls missing in the notification | Allow notifications for Telos |
| Album shows twice | The files have different album ids. Fix the tags so they match, then rescan |
| Search finds nothing in Greek | The text must exist in title, artist or album. Accents and capitals are ignored |

## Home, Now Playing and sharing

The first tab is **Home**: genre chips (from the tags of your files, Android 11 or newer), **Quick picks** (a grid of album tiles from what you played recently or most, and the newest albums) and shelves for recently played, albums, artists and decades. The play history is kept only on the device. The other tabs are Songs, Albums, Artists and [Playlists](#saved-playlists).
**Now Playing** has large rounded artwork, a background gradient taken from the artwork colour and a handle that opens **Up next**, **Lyrics** and **Related**. Reduced animations switch the colour animation off.
Long-press a song (or use its more icon) for **Play** and **Share** (the audio file); albums and artists share a list of titles.


<!-- /coderabbit-ai-generated:v1 -->