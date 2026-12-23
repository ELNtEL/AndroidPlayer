# PixMedia

A music player for Android. It plays the songs on your phone offline. It can also search
YouTube, play songs from there, and save the ones you want to keep.

It looks like an old pocket device, and takes its colors from the cover of the song that is playing.

## Download
1. On your phone, open the [latest release](https://github.com/ELNtEL/AndroidPlayer/releases/latest) and download `PixMedia-….apk`.
   If your phone says that the app is not compatible, take the file that ends in `-32bit.apk` instead.
2. Open the file. Android asks whether your browser may install apps: allow it, then install.
3. Open PixMedia and let it read your music.

It needs Android 8 or later. Install newer versions over the old one: your
playlists and settings stay.

Please only download songs that you are allowed to.

## Build
Double-click `build-and-install.cmd` to build and install on a connected phone (it does not run the tests). Or by hand:
```powershell
$env:JAVA_HOME = "$HOME\Android\jdk-17"
.\gradlew.bat assembleRelease      # app\build\outputs\apk\release\app-release.apk
.\gradlew.bat testDebugUnitTest    # tests; screen images go to app\build\screenshots
```
The tests use a PC build of the equalizer. Rebuild it after changing any C++ (needs g++, from Git Bash):
```sh
sh dsp-tests/build.sh && ./dsp-tests/build/dsp_tests.exe
```
The Android SDK is in `~\Android\Sdk`, set in `local.properties`.

## Layout
| Path (under `app/src/main/java/com/wondle/player`) | Purpose |
|---|---|
| `data/scan` | Reads MediaStore (query only) and works out what changed |
| `data/db` | Room database: library, playlists, queue, EQ profiles |
| `data/settings` | Saved settings (DataStore) |
| `data/youtube` | Searching YouTube and finding the sound of a video, with yt-dlp |
| `data/download` | YouTube links, the download queue, and saving to `Music/PixMedia` |
| `playback` | The playback service, queue, sleep timer and output detection |
| `playback/EqAudio.kt` | Connects the equalizer to Media3's audio path |
| `eq` | EQ settings, profiles, file formats, and the bridge to C++ |
| `ui` | Compose screens and their ViewModels |
| `ui/pixel` | The device: drawing with big pixels, letters, colors from covers, keys and layouts |

`ui/pixel/DeviceArt.kt` draws everything into plain arrays of colors, without Android. `PixelUi.kt`
puts those pictures on the screen and adds touch. Keys and sliders are pictures, so each one needs a
`contentDescription` for screen readers and tests. Lists use normal text in a fine pixel font, and
`ui/library/HidingBars.kt` moves the header and keys away while they scroll.

The equalizer itself is C++, in `app/src/main/cpp/dsp`. Its tests are in `dsp-tests`.

## Known limits
- Hi-res files keep their sample rate, but are played with 16-bit resolution: Media3 converts them
  before custom audio processing. The output of the equalizer is dithered to 16-bit.
- Bluetooth devices with exactly the same name share their EQ settings.
- Upright only.
- Downloading needs Android 10 or later. Playing from YouTube works on every version.
- Playing from YouTube starts after a few seconds and uses about 1 MB of data per minute.
- YouTube changes often: if everything from there fails, try again later, since the app updates yt-dlp itself.

GitHub builds and tests every push, also on virtual phones: see `.github/workflows/check.yml` and
`phone-tests/smoke.py`. What comes next is in [ROADMAP.md](ROADMAP.md).

See [PHONE-TESTS.md](PHONE-TESTS.md) for what can only be checked on a phone.

## Your own version
A folder outside this project can turn the app into another version, with its own look, name and icon, that is
installed next to this one: `./gradlew assembleRelease -Pedition=<folder>`. It contains

- `edition.properties`: the `id` of the app, such as `com.example.player`, and its `versionCode`
- `kotlin/`: a file that defines `val edition: Edition` in the package `com.wondle.player.ui.edition`. `Edition.kt`
  lists what can be changed
- `res/`: resources that replace those of the app with the same name

## Release
1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`, and describe the changes in `CHANGELOG.md`.
2. On the Actions page, choose **Release**, then **Run workflow**. GitHub then runs every check,
   builds the APKs, signs them and publishes them. Nothing is published if a check fails.

Releases are signed with a key that is not in this repository. Android refuses updates signed with
another key, so losing it means that everyone has to reinstall.

## License
[GPL-3.0](LICENSE). Downloading uses [youtubedl-android](https://github.com/yausername/youtubedl-android),
[yt-dlp](https://github.com/yt-dlp/yt-dlp) and FFmpeg. Lists are set in
[Jersey 15](licenses/Jersey-15-OFL.txt).
