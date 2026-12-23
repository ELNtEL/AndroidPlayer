# Roadmap

One milestone at a time. Each one ends with something you can install and use.

## M1 (0.8.0): the new design works
**MVP:** everything the old version did, in the pixel design, on one real phone.
- [x] It builds, and all automatic tests pass
- [x] Installed on El's phone over 0.7.0, with the library still there
- [ ] One song downloaded from a pasted YouTube link
- [ ] PHONE-TESTS.md sections A to G pass

## M2 (in 1.0.0): search and play from YouTube
**MVP:** type a name, tap a result and hear it, with the equalizer, without downloading.
- [x] Results with picture, title, channel and length, and clear messages when it doesn't work
- [x] The queue accepts songs that aren't on the phone, also after a restart
- [x] The next song is prepared early, and expired links are renewed
- [x] **Keep** saves the song to the library
- [ ] It works on a real phone, on Wi-Fi and on mobile data

## M3 (1.0.x): it works on other phones
**MVP:** someone else can install it and play their music.
- [x] Every push is tried on virtual phones with Android 8, 10, 13 and 16, in four screen sizes
- [ ] 30 minutes of background playback on a real Samsung, and on a real Xiaomi or Oppo
- [ ] Smooth scrolling on a cheap phone
- [x] A separate APK for 32-bit phones

## M4 (1.0.0): public on GitHub
**MVP:** a stranger can download it from the Releases page and update it later.
- [ ] A signing key of its own, with a backup (before anyone else installs it: it can't be changed later)
- [x] License (GPL-3.0, like the YouTube library)
- [ ] README with screenshots and install steps, and the repository made public
- [ ] Tagging a version builds the APKs and publishes them

## M5 (1.1.0): recommendations
**MVP:** hold a song > Find similar.
- [ ] Similar songs from YouTube's Mix, without an account
- [ ] "For you" from what is played most, worked out on the phone

## Maybe later
Synced lyrics, home screen widget, visualizer, tape mode, listening stats, crossfade.
