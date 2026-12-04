# Crate (Android)

Paste a YouTube playlist link -> every song is converted to MP3 and saved in **Music/MusicConverter**
with title, artist, album artist, album, genre, cover art and lyrics already embedded.
Built to read correctly in **Poweramp** (and any player that reads ID3 tags).

## Build the debug APK (GitHub Actions)
1. Upload the *contents* of this folder to a GitHub repo (the `.github` folder must come along).
2. Actions tab -> "Build debug APK" -> Run workflow (it also runs on every push).
3. Download the `MusicConverter-debug-apk` artifact, unzip it, install `app-debug.apk`.

Local alternative: open the folder in Android Studio, or `gradle wrapper && ./gradlew assembleDebug`.
Debug builds are signed automatically with the standard Android debug key.

## The interface
A record-pressing-plant theme:
- **Turntable** - a vinyl record spins while songs are processed; the tonearm lowers onto it and travels
  inwards as the job progresses. The current song's cover art is the record's label and tints the screen.
- **Find -> Match -> Press** stepper shows which stage you are in.
- **The crate** - each song is a sleeve with a live progress ring, a check when done, and the reason if it failed.
- **Presses (1-4)** - how many songs are converted at the same time (default 3).
- **Receipt** - when a run finishes you get confetti and counted-up totals (songs, synced/plain lyrics, skipped, failed).

## Speed
- Several songs convert at once ("presses"); more presses = faster, but a warmer phone.
- A song's cover art and lyrics are fetched *while its audio downloads*, not after.
- Artist/cover matching runs three lookups at once (spaced to respect the services' rate limits).
- No more fixed pause between songs; stalled connections time out after 20 s; videos that can never
  work (private, removed, age-restricted, region-locked) are not retried.
- Each finished song shows how long it took; the hero shows an estimated time remaining.

## When YouTube refuses a song
yt-dlp is tried three ways (default, "android" client, "android_vr" client). The reason is shown in plain
words under the song. Failed songs are never marked as done, so the main button becomes **RETRY FAILED (n)**
and only retries those. Tap "Update yt-dlp" in the menu first - most fixes arrive that way.

## What happens to each playlist
1. **Find** - yt-dlp lists the songs.
2. **Match** - each song is looked up on Deezer (then iTunes) for the real artist, title, album,
   genre and cover art. Only confident matches are used; the rest are marked "Check match".
3. **Press** - audio is downloaded and converted to 192 kbps MP3.
4. **Tag** - ID3v2.3 (UTF-16): title, artist, album artist, album, genre, cover (APIC), lyrics (USLT).
5. **Lyrics** - from LRCLIB. If the MP3 is the same length as the lyrics' track (+-3 s) they are
   embedded **timed** (`[mm:ss.xx]` lines, which Poweramp scrolls in sync); otherwise as plain text.

Tap any song to correct title / artist / album / genre / cover. "Edit all" changes everything at once.

## Poweramp
- Add `Music/MusicConverter` to Poweramp's music folders and let it scan.
- If a song shows no lyrics right away, rescan the library in Poweramp.
- Artist and genre are written as a single value (Poweramp splits multi-value tags on `;` and `//`);
  album artist is set so an album stays together.

## The player
Crate also plays music. Tabs along the bottom: **Press** (the converter, unchanged), **Library**, **Playing**, **DSP**.
- **Library** lists the device's music (MediaStore), filters to songs pressed by Crate, searches, and keeps playlists.
  Songs finished by the converter appear automatically (the converter triggers a rescan; a MediaStore observer also keeps it current).
  Without the audio permission only Crate's own songs are visible.
- **Playing** - cover, seek bar, shuffle/repeat, queue, and a live spectrum drawn from the audio actually playing.
- **DSP** - equaliser (bands come from the device), presets, bass boost, stereo widening, loudness gain. Applied to the real
  audio session via Android audio effects; controls a device cannot honour are shown as "not supported".
- Playback runs in a Media3 `MediaSessionService`: it continues in the background, shows notification / lock-screen controls,
  and skips unreadable files instead of stopping.

## Tests (no Android SDK needed)
`bash tests/run_all.sh` runs: a static analysis of the Kotlin, ~300 unit tests of the Java core,
and real-MP3 tests (ffmpeg builds files, the code tags them, ffprobe reads them back, audio is
checked bit-for-bit). Needs a JDK and ffmpeg.

## Layout
- `app/src/main/java/.../core/*.java` - pure Java, unit-tested: ID3 writer, MP3 length reader, LRC parser,
  match scoring, lyrics chooser, file names, yt-dlp error reader, progress/ETA maths
- Player: `PlaybackService`, `AudioEngine`, `DspEngine` (+`DspStore`), `SpectrumTap`, `LocalLibrary`, `PlayerModels`, `LibraryScreen`,
  `NowPlayingScreen`, `DspScreen`, `VisualizerView`, `PlayerComponents`, `CrateRootScreen`
- `app/src/main/java/.../*.kt` - app: UI (Compose: Theme, Turntable, Components, Dialogs, MainScreen),
  yt-dlp engine, parallel converter, network lookups, MediaStore saving
