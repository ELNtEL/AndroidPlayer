# Phone test list

Install over the version already there (your library and settings stay):

```powershell
& "$HOME\Android\Sdk\platform-tools\adb.exe" install --user 0 -r "$HOME\AndroidPlayer\app\build\outputs\apk\release\app-release.apk"
```

If something fails, note its number and what you saw. Start with a low volume.

## A. First five minutes
1. The app opens, and your songs from before are still there.
2. Tap a song. It plays, and the mini player appears. Tap that to open the player.
3. Open **EQ**. The line under the title shows the output and a sample rate, such as "44.1 kHz".
   No rate while music plays means the equalizer is not being used: stop and tell me.
4. Choose **Bass**, then tap the big **EQ is on** button a few times. You hear the difference, without clicks.

## B. Background playback
5. Lock the screen. Music continues, and the lock screen shows the cover and working buttons.
6. Notification: pause, next, previous and dragging the position all work.
7. Unplug wired headphones, or switch Bluetooth headphones off. Music pauses and does not jump to the speaker.
8. Headphone buttons: play/pause and next.
9. Get a phone call or start a video. Music pauses. After a call it continues.
10. Swipe the app away while paused, then reopen it. The queue and position are back. Also try after restarting the phone.
11. An album with songs that run into each other plays without a gap.
12. Shuffle, repeat, and in the queue: drag a song, remove one, tap one.

## C. Equalizer
13. Drag points on the graph while music plays: smooth, no clicks. Pinch to change a band's width.
14. **Parametric**: type a frequency such as 123,4, and a negative gain. Add and delete a band.
15. **Match loudness** on, then compare EQ on and off: both should sound about equally loud.
16. Menu > Save as, then Export this curve. Delete the profile and import the file again.
17. Import an AutoEq "ParametricEQ.txt" for your headphones.
18. Set Bass on the speaker, then connect Bluetooth. It should switch to its own setting (flat at first).
    Change it, disconnect, reconnect: each output gets its own curve back.
19. The spectrum moves in time with the music.
20. Play one file of each type you own: MP3, M4A, FLAC, OGG, Opus, WAV, and a hi-res FLAC.

## D. Library
21. Albums, Artists, Folders: open one of each. Back returns to the same place in the list.
22. Search for something with an accent, without typing the accent.
23. Song menu > Add to playlist > New playlist, and type a name. The PC tests can't cover typing in that window.
24. In a playlist: drag to reorder, remove a song, rename the playlist, delete it.
25. Scroll fast through Songs and Albums. It should stay smooth.

## E. Sleep timer (moon icon)
26. Set 10 minutes: the sound fades out over the last 10 seconds, then pauses. Also try End of this song.

## F. YouTube links
27. Songs > the download icon. Paste a link and tap Download. The first one is slow, because it unpacks
    and updates yt-dlp. The song then appears in Songs by itself, with its cover, and plays with the EQ.
28. In YouTube: Share > Player. You stay in YouTube, and the song is in the library afterwards.
29. Start a long video and cancel it with the X. Nothing is left in Songs.
30. Start one, lock the screen, and wait. It finishes.
31. Download the same link twice. The second time it says it is already on your phone.
32. Turn off Wi-Fi and data, then try a new link. You get a message, not a crash.

## G. The long test
33. Use all 10 bands, turn the screen off and listen for 30 minutes. There should be no dropouts, stutters or stops.
    If it stops: Settings > Apps > Player > Battery > Unrestricted, and try again.
