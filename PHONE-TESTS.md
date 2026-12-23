# Phone test list

Install over the version already there (your library and settings stay):

```powershell
& "$HOME\Android\Sdk\platform-tools\adb.exe" install --user 0 -r "$HOME\AndroidPlayer\app\build\outputs\apk\release\app-release.apk"
```

If something fails, note its number and what you saw. Start with a low volume.

## A. First five minutes
1. The app opens, and your songs from before are still there.
2. Tap a song. It plays, and the mini player appears. Tap that to open the player.
   The whole device takes the colors of the cover.
3. Tap the player's screen, then **Equalizer**. Its top line shows the output and a sample rate, such as
   "44.1 KHZ". No rate while music plays means the equalizer is not being used: stop and tell me.
4. Choose **Bass**, then tap the **EQ ON** key a few times. You hear the difference, without clicks.

## B. Background playback
5. Lock the screen. Music continues, and the lock screen shows the cover and working buttons.
6. Notification: pause, next, previous and dragging the position all work.
7. Unplug wired headphones, or switch Bluetooth headphones off. Music pauses and does not jump to the speaker.
8. Headphone buttons: play/pause and next.
9. Get a phone call or start a video. Music pauses. After a call it continues.
10. Swipe the app away while paused, then reopen it. The queue and position are back. Also try after restarting the phone.
11. An album with songs that run into each other plays without a gap.
12. Shuffle, repeat, and in the queue: drag a song by its handle, hold one to remove it, tap one.

## C. Equalizer
13. **Expert**: drag points on the graph while music plays: smooth, no clicks. Pinch to change a band's width.
14. In Expert, type a frequency such as 123,4, and a negative gain. Add and delete a band.
15. **Match loudness** on, then compare EQ on and off: both should sound about equally loud.
16. **More** > Save as, then Export this curve. Delete the profile and import the file again.
17. Import an AutoEq "ParametricEQ.txt" for your headphones.
18. Set Bass on the speaker, then connect Bluetooth. It should switch to its own setting (flat at first).
    Change it, disconnect, reconnect: each output gets its own curve back.
19. The spectrum moves in time with the music.
20. Play one file of each type you own: MP3, M4A, FLAC, OGG, Opus, WAV, and a hi-res FLAC.

## D. Library
21. Albums, Artists, Folders: open one of each. Back returns to the same place in the list.
22. Search for something with an accent, without typing the accent.
23. Hold a song > Add to playlist > New playlist, and type a name. The PC tests can't cover typing in that window.
24. In a playlist: drag to reorder, remove a song, rename the playlist, delete it.
25. Scroll fast through Songs and Albums. It should stay smooth.

## E. Sleep timer
26. Tap the player's screen > Sleep. Set 10 minutes: the sound fades out over the last 10 seconds, then pauses. Also try End of this song.

## F. YouTube links
27. Copy a link in YouTube. In PixMedia, press the last key in the library, then **Links** at the top right, then **Paste link**. The first one is slow, because it unpacks
    and updates yt-dlp. The song then appears in Songs by itself, with its cover, and plays with the EQ.
28. In YouTube: Share > PixMedia. You stay in YouTube, and the song is in the library afterwards.
29. Start a long video and press **Cancel**. Nothing is left in Songs.
30. Start one, lock the screen, and wait. It finishes.
31. Download the same link twice. The second time it says it is already on your phone.
32. Turn off Wi-Fi and data, then try a new link. You get a message, not a crash.

## G. The device
33. Turn the dial: it turns with your finger, and the song jumps to that place when you let go.
34. Drag Low, Mid and Hi while music plays. You hear each one, without clicks. Tap one to open the equalizer.
35. Play songs with very different covers. The colors change and everything stays readable. Never orange.
36. A song with a long title: it scrolls. A song with an Arabic title is readable.
37. Library: hold a song, an album and an artist for their menus. Tap the right of the top line to sort.
38. Drag the bar at the right of a long list.
39. Find: with the keyboard open, you can still scroll to the last result.
40. Settings > Dark case. The clock and battery stay readable on both.

## H. The long test
41. Use all 10 bands, turn the screen off and listen for 30 minutes. There should be no dropouts, stutters or stops.
    If it stops: Settings > Apps > PixMedia > Battery > Unrestricted, and try again.

## I. Notification and lock screen
- Play songs with different covers. The notification and lock screen show the pixel cover, also for songs without one.
- Press shuffle and repeat there. Their icons change, and so do the ones in the app. Change them in the app too.
- Save a song from YouTube. The notification shows a small screen. Expand it: the picture appears from top to bottom.

## J. YouTube
Needs a connection. The first search is slow, because yt-dlp unpacks and updates itself.
- Press the last key in the library and search for a song. Results show pictures, channels and lengths.
- Tap one. The player shows TUNING IN, then it plays. Drag Low, Mid and Hi, and turn the dial.
- Lock the phone for a whole song. Do it once on Wi-Fi, and once on mobile data.
- Hold a result > Add to queue, twice. The songs follow each other without a long wait.
- Press **Keep** in the player. Afterwards the song is in the library, and the result says "On your phone".
- Turn on airplane mode and tap a result: a clear message, and nothing is skipped. Turn it off and press Play.
- Close the app with a YouTube song in the queue, and open it again. The song is still there and plays.
