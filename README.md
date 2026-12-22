# Player

A personal Android music player. It plays offline, and only uses the internet to download songs
from YouTube links that you give it.

It looks like an old pocket device, and takes its colors from the cover of the song that is playing.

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
| `data/download` | YouTube links: the queue, yt-dlp, and saving to `Music/Player` |
| `playback` | The playback service, queue, sleep timer and output detection |
| `playback/EqAudio.kt` | Connects the equalizer to Media3's audio path |
| `eq` | EQ settings, profiles, file formats, and the bridge to C++ |
| `ui` | Compose screens and their ViewModels |
| `ui/pixel` | The device: drawing with big pixels, letters, colors from covers, keys and layouts |

`ui/pixel/DeviceArt.kt` draws everything into plain arrays of colors, without Android. `PixelUi.kt`
puts those pictures on the screen and adds touch. Lists, keys and sliders are pictures, so each one
needs a `contentDescription` for screen readers and tests.

The equalizer itself is C++, in `app/src/main/cpp/dsp`. Its tests are in `dsp-tests`.

## Known limits
- Hi-res files keep their sample rate, but are played with 16-bit resolution: Media3 converts them
  before custom audio processing. The output of the equalizer is dithered to 16-bit.
- Bluetooth devices with exactly the same name share their EQ settings.
- 64-bit (arm64) phones only, and upright only.
- Downloading needs Android 10 or later. YouTube changes often: if every download fails, try again
  later, since the app updates yt-dlp itself.

GitHub builds and tests every push, also on virtual phones: see `.github/workflows/check.yml` and
`phone-tests/smoke.py`. What comes next is in [ROADMAP.md](ROADMAP.md).

See [PHONE-TESTS.md](PHONE-TESTS.md) for what can only be checked on a phone.
