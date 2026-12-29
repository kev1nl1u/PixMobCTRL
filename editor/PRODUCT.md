# Product

<!-- impeccable:product-schema 1 -->

## Platform

web

## Users

The owner of PixMobCTRL, on a computer with a mouse, writing light shows for Coldplay songs that the Android app then plays on a PixMob wristband. Product truth shared with the app lives in `../PRODUCT.md`.

## Product Purpose

A show editor: load a song, play it, and lay colored lights and flashes along it on a timeline, then export the show as the JSON the app imports. Success is a finished show for a song in one sitting, with repeated passages built once as macros and stamped wherever they recur.

## Positioning

The editor writes the app's own show format (hold, off, flash, effects, channels) on the song's real timeline, with the waveform to aim at, and previews the wristband the way the app's Show screen does.

## Operating Context

Desktop browser; the editor is static files on a private server. Songs come from a file on the computer or from a Navidrome server on the same origin, so titles and artists match what the music app reports.

## Capabilities and Constraints

- Load a song from a file (MP3, FLAC, others the browser plays) or from Navidrome search; play, pause, seek; show position and duration.
- Pick a color from presets (the app's presets and the colors the Music of the Spheres show uses) or any color; the wristband carries 6 bits per channel.
- Lights (holds), effects (strobe, pulse, rainbow, police, twinkle, fire, confetti, glow) and flashes on a timeline, each with its start and length.
- Advanced mode, off until turned on: a row for each wristband channel (1 to 31, up to 8 rows) besides the one for all. A channel's lights cover the ones for all on its wristbands only.
- Select part of the sequence by click and drag; right-click menu with Save as macro. Macros are independent copies once placed (owner's choice), reusable in any song.
- Export the show for the app (JSON, the app's Import); import an existing show to edit it.
- Times the wristband supports: 0, 32, 96, 192, 480, 960, 2400, 3840 ms for attack, sustain and release.

## Brand Commitments

Same product as the Android app (repository PixMobCTRL); the app's visual world is "Braccialetto acceso": the wristband's frosted shell lit from inside, Archivo type.

## Evidence on Hand

- The six bundled shows in `../app/src/main/assets/shows`, and the colors from the public concert IR capture listed in `../PRODUCT.md`.
- No song audio is bundled: songs come from the owner's files or Navidrome.

## Product Principles

1. The song's timeline is the workspace: everything sits at the time it happens.
2. Build once, place many times: macros remove repetition.
3. What the preview shows is what the app will send.
4. The export is the app's format, with nothing to fix by hand.
