"""Uses the app on a connected (virtual) phone and stops at the first thing that goes wrong.

Usage: python3 phone-tests/smoke.py app.apk screenshots-folder [width height density]
"""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

APP = "com.wondle.player"
SONGS = [("Blue Hour", "Ann", 300), ("Cold Start", "Kernel", 440), ("Last Ferry", "Nour", 550)]


def adb(*args, check=True, binary=False):
    done = subprocess.run(["adb", *args], capture_output=True, timeout=240)
    if check and done.returncode:
        raise SystemExit(f"adb {' '.join(args)} failed: {done.stderr.decode()}{done.stdout.decode()}")
    return done.stdout if binary else done.stdout.decode(errors="replace")


def shell(command, check=True):
    return adb("shell", command, check=check)


def screenshot(name):
    (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", binary=True))


def check_alive(step):
    crash = adb("logcat", "-d", "-b", "crash")
    if APP in crash:
        raise SystemExit(f"The app crashed at: {step}\n{crash[-6000:]}")
    if not shell(f"pidof {APP}", check=False).strip():
        raise SystemExit(f"The app is not running any more at: {step}")


def nodes():
    """What a screen reader would find, as (words, middle)."""
    shell("rm -f /sdcard/window.xml", check=False)
    shell("uiautomator dump /sdcard/window.xml", check=False)
    text = shell("cat /sdcard/window.xml", check=False)
    if "<hierarchy" not in text:
        return []
    found = []
    for node in ET.fromstring(text[text.index("<"):]).iter("node"):
        words = node.get("content-desc") or node.get("text")
        box = [int(n) for n in re.findall(r"-?\d+", node.get("bounds"))]
        if words and box[2] > box[0] and box[3] > box[1]:
            found.append((words, ((box[0] + box[2]) // 2, (box[1] + box[3]) // 2)))
    return found


def find(wanted, seconds=40):
    """Waits for something with exactly these words, or that begins with them if they end in *."""
    start = wanted.rstrip("*").lower()
    end = time.time() + seconds
    seen = []
    while time.time() < end:
        seen = nodes() or seen
        for words, middle in seen:
            if words.lower() == start or (wanted.endswith("*") and words.lower().startswith(start)):
                return middle
        check_alive(f"looking for “{wanted}”")
        time.sleep(1)
    screenshot("not-found")
    raise SystemExit(f"Not on the screen: “{wanted}”. Found: {[w for w, _ in seen]}")


def tap(start):
    x, y = find(start)
    shell(f"input tap {x} {y}")
    time.sleep(1.5)
    check_alive(f"after tapping “{start}”")


def back():
    shell("input keyevent KEYCODE_BACK")
    time.sleep(1.5)


def playing():
    sessions = shell("dumpsys media_session")
    part = sessions[sessions.find(APP):]
    return re.search(r"state=(PLAYING\()?3|state=PlaybackState \{state=(PLAYING\()?3", part) is not None


def wait_playing(wanted):
    for _ in range(20):
        if playing() == wanted:
            return
        time.sleep(1)
    print(shell("dumpsys media_session")[:4000])
    screenshot("playback")
    raise SystemExit("The song didn't start" if wanted else "The song didn't pause")


APK, OUT = sys.argv[1], Path(sys.argv[2])
OUT.mkdir(parents=True, exist_ok=True)
sdk = int(shell("getprop ro.build.version.sdk"))
if len(sys.argv) > 3:
    width, height, density = sys.argv[3:6]
    shell(f"wm size {width}x{height}")
    shell(f"wm density {density}")
    time.sleep(3)

print("Making songs")
for _ in range(60):  # The storage appears a little after the phone has started.
    if "ready" in shell("mkdir -p /sdcard/Music && touch /sdcard/Music/.test && rm /sdcard/Music/.test && echo ready", check=False):
        break
    time.sleep(2)
for i, (title, artist, tone) in enumerate(SONGS):
    name = f"{title.replace(' ', '_')}.mp3"
    subprocess.run(
        ["ffmpeg", "-loglevel", "error", "-y", "-f", "lavfi", "-i", f"sine=frequency={tone}:duration=120",
         "-metadata", f"title={title}", "-metadata", f"artist={artist}", "-metadata", "album=Tests", f"/tmp/{name}"],
        check=True,
    )
    adb("push", f"/tmp/{name}", f"/sdcard/Music/{name}")
    shell(f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Music/{name}", check=False)
if sdk >= 30:  # Newer versions ignore that message, so ask Android's music list directly.
    shell("content call --uri content://media --method scan_volume --arg external_primary", check=False)
time.sleep(5)
print(shell("content query --uri content://media/external/audio/media --projection title:is_music", check=False))

print("Installing")
adb("install", "-r", APK)
adb("logcat", "-c", check=False)
adb("logcat", "-b", "crash", "-c", check=False)
shell(f"am start -W -n {APP}/.MainActivity")
find("Allow access")
screenshot("01-permission")
shell(f"pm grant {APP} android.permission.{'READ_MEDIA_AUDIO' if sdk >= 33 else 'READ_EXTERNAL_STORAGE'}")
if sdk >= 33:
    shell(f"pm grant {APP} android.permission.POST_NOTIFICATIONS")
shell(f"am force-stop {APP}")
shell(f"am start -W -n {APP}/.MainActivity")

print("Library")
find("Blue Hour*")
screenshot("02-songs")
for tab in ("Albums", "Artists", "Folders", "Playlists"):
    tap(tab)
    screenshot(f"03-{tab.lower()}")
tap("Songs")

print("Playing")
tap("Blue Hour*")
wait_playing(True)
time.sleep(3)
check_alive("while playing")
screenshot("04-playing")
shell("cmd statusbar expand-notifications")
time.sleep(3)
screenshot("04-notification")
buttons = re.findall(r"mName='?([^,']+), mIcon", shell("dumpsys media_session"))
print("Notification buttons:", buttons)
if not any("Shuffle" in b for b in buttons) or not any("Repeat" in b for b in buttons):
    print("\n".join(line for line in shell("dumpsys media_session").splitlines() if "actions" in line))
    raise SystemExit("Shuffle and repeat are missing from the notification")
shell("cmd statusbar collapse")
time.sleep(1)
shell("input keyevent KEYCODE_SLEEP")
time.sleep(2)
shell("input keyevent KEYCODE_WAKEUP")
time.sleep(2)
screenshot("04-lock-screen")
shell("wm dismiss-keyguard")
time.sleep(1)
check_alive("after the notification and lock screen")
shell("input keyevent KEYCODE_MEDIA_PAUSE")  # The screen must be still before its words can be read.
wait_playing(False)
tap("Playing: Blue Hour*")
find("Position in the song")
screenshot("05-player")
tap("Next")
find("Cold Start*")
tap("Queue")
find("Clear upcoming songs")
screenshot("06-queue")
tap("Back to the player")
tap("Low tones")
find("Expert settings")
tap("Bass")
screenshot("07-equalizer")
tap("Expert settings")
find("Back to the sliders")
screenshot("08-expert")
tap("Back to the sliders")
tap("Back to the player")
tap("Library")

print("Other screens")
tap("Find")
shell("input text ferry")
find("Last Ferry*")
screenshot("09-find")
back()  # Closes the keyboard, if there is one.
if any(w.startswith("Songs, artists") for w, _ in nodes()):
    back()
tap("Songs")
tap("YouTube")
find("Search YouTube")
shell("input text piano")
tap("Start the search")
# YouTube often refuses GitHub's computers. That is not the app's fault, but it must say so clearly.
answer = ""
for _ in range(60):
    words = [w for w, _ in nodes()]
    check_alive("while searching YouTube")
    answer = next((w for w in words if w.startswith(("No luck", "Nothing found"))), "")
    results = [w for w in words if ", " in w and w not in ("Songs, artists, albums",) and not w.startswith(("Playing", "Searching", "Search ", "Links"))]
    if answer or len(results) > 2:
        break
    time.sleep(3)
screenshot("10-youtube")
if answer:
    print(f"YouTube search: {answer}")
elif len(results) > 2:
    print(f"YouTube search: {len(results)} results, such as {results[:2]}")
    tap(results[0])
    for _ in range(30):
        if playing():
            break
        time.sleep(2)
    online = playing()
    print("YouTube playback: " + ("it plays" if online else "it didn't start"))
    if not online:
        log = adb("logcat", "-d", "-v", "brief", "YtDlp:*", "ExoPlayerImplInternal:*", "*:S")
        print("\n".join(line[:400] for line in log.splitlines()[-40:]))
    check_alive("while playing from YouTube")
    screenshot("10-youtube-playing")
    shell("input keyevent KEYCODE_MEDIA_PAUSE")
else:
    raise SystemExit(f"YouTube search never finished. Found: {words}")
if sdk >= 29:
    tap("Links")
    find("Paste a YouTube link")
    screenshot("10-add")
    tap("Back to YouTube")
tap("Songs")
tap("List options")
tap("Settings")
find("Dark case*")
tap("Dark case*")
screenshot("11-settings")
tap("Back")
find("Blue Hour*")
screenshot("12-dark")

print("In the background")
tap("Blue Hour*")
wait_playing(True)
shell("input keyevent KEYCODE_HOME")
time.sleep(10)
check_alive("in the background")
wait_playing(True)
print(f"PASSED on Android API {sdk}")
