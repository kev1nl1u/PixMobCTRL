A Kotlin Android APP to send IR signals and control PixMob bracelets.<br/>
Work in progress

## Structure

- `core/`: pure Kotlin protocol library (no Android). Encoder/decoder for every known PixMob IR command,
  transmit pattern packing, commands from JSON maps, light shows (`Show`, `ShowPlayer`, `ShowSpec`).
  Reusable from a desktop app.
- `app/`: Android app using the phone's IR blaster (`ConsumerIrManager`): shows synced to the music app,
  live effects, test tools.
- `editor/`: web editor for the shows (React, TypeScript, Vite), a static site.

Protocol from [jamesw343/PixMob_IR](https://github.com/jamesw343/PixMob_IR) (dumped NY8A054E firmware).
`core` is checked against its Python reference bit for bit (`core/src/test`), plus real show recordings
from [danielweidman/pixmob-ir-reverse-engineering](https://github.com/danielweidman/pixmob-ir-reverse-engineering).

## Protocol in short

- Frame: `0x80`, checksum, header, body; 6 or 9 bytes. 6-bit fields, colors in G, R, B order.
- Each 6-bit byte maps to an 8-bit symbol through a 64-entry table; checksum = table entry of bits 7..2 of the symbol sum.
- Sent LSB first, ~694 µs per bit, 1 = 38 kHz carrier. A 9-byte frame takes ~44 ms.
- Wristbands sleep after ~60 s without frames; the firmware (OTP MCU) cannot be replaced, only the EEPROM settings.

## Build

```
./gradlew :core:test :app:testDebugUnitTest :app:assembleDebug
```

`app` tests walk every page with Robolectric, so a crash shows up without a phone.

## Trying it on a wristband

- **Show**: the song playing, with the screen lit as the wristband is (the same frames drive both), its show strip, a track bar to drag and previous / next. The app follows the music app picked in Settings through its media browser service, as Android Auto does, so no permission is needed; Symfonium accepts any app, Spotify refuses. Songs with a show start their show by themselves: a show belongs to the song with its title and artist (case,
  "(Live)" and " - Remastered" aside). A song playing without one gets **Pick its show**, which moves a
  recorded or imported show to that song, or copies a bundled one.
- **Songs**: every show with its real strip at one time scale; one tap asks the music app for the song (Symfonium through its API) and the show follows it. With no music app the show runs from 0:00.
- **Manual**: **Simple** holds a color in one tap and has Flash, Hold, Off and the effects on chips; **Advanced** has color, envelope, chance and group (0 = all), live effects with BPM and tap tempo, firmware identification, group scan, raw IR and the log. **Rec** in the bar records the buttons over the song from that point until stopped; the rest of the show stays.
- **Settings**: the music app to follow, Import and Share of show files, infrared status. An imported show
  replaces the one of the same song, and takes over at once if that song is on.

## Shows

`app/src/main/assets/shows/*.json`, each a list of shows:

```json
{
  "title": "Yellow", "artist": "Coldplay", "bpm": 87,
  "cues": [
    { "at": "0:33.4", "type": "hold", "color": "#CCAC00", "fade": 2400 },
    { "at": "0:47.0", "type": "flash", "color": "#FCFCFC", "sustain": 192, "release": 960 },
    { "at": "1:52.0", "type": "effect", "effect": "twinkle", "color": "#FCD400" },
    { "at": "4:21.3", "type": "off", "fade": 3840 }
  ]
}
```

- `hold`: the color stays on, fading in over `fade` ms, until the next hold, off or effect. `off` holds black;
  with `fade` it fades out whatever is on.
- `effect`: a Live effect at `bpm` (the song's by default), steps counted from `at`. `confetti` flashes the
  `colors` list in turn, one a step, or random hues without it.
- `flash`: one flash (`attack`, `sustain`, `release` in ms, `chance` in %) over the hold, which comes back after it.
- Any other `type` is a command in `CommandSpec` format (e.g. `setColor`), sent once.
- `at` is `m:ss.s` or seconds; `group` (0 = all) works on every cue; `program` lists commands sent when the show starts.

The bundled Coldplay shows are not the concert's. A Sky Full of Stars was written in the show editor; in the
other five, cues sit on the vocal lines of the studio versions (timed from synced lyrics), with the colors and
moves the Music of the Spheres show uses in public captures (holds with a 3840 ms sustain resent every few
seconds, fades to black, glows with 32% chance, flashes). The real per-song sequences are not public: the only
concert recording (danielweidman's `datalog.txt`) holds ~800 frames over half an hour, without song names.

## Show editor

`editor/` writes the shows the app imports. Open a song (a file, or a Navidrome server reachable from the
same origin), play it, and lay lights, effects and flashes on the timeline under its waveform:

- double-click a lane, or keep a number key pressed while the song plays to record a light of that color
  for as long as the key is down; F drops a flash at the playhead;
- drag across the sequence to select a passage, right-click and **Salva come macro**; macros stay in the
  browser for every song and each insert is an independent copy (drag one onto the timeline);
- a selected light fades in and out over the times the wristband supports (up to 3.84 s): the fade-out
  is exported as an `off` with `fade`, timed to end dark with the light;
- a confetti takes a list of colors (up to 12) that it flashes in turn;
- the preview at the top right plays the wristband as the app's Show screen does;
- **Esporta per l'app** downloads `Artist - Title.json`: in the app, Settings, Import a show. Title and
  artist must match what the music app reports, as the app finds shows by them.

```
cd editor && npm install && npm run build   # dist/: static files, work under any path
npm test                                     # model and export tests
```

The welcome screen offers the app's six shows (copied from `app/src/main/assets/shows` at build time) as
starting points.

## Tested wristbands

| Wristband | Firmware | Notes |
| :-------- | :------: | :---- |
| Coldplay Music of the Spheres, no label | 0x02 | group 8 after the show; Hold works (sustain 3840, release 0, resent every 1.5 s), a single frame with release 0 does not keep the color on; Single Color Ext works with the GST flag; Set Config shows nothing with the GST flag; frames with on-start show nothing, and no on-start loop is replayed at power-on, with or without the GST flag |
