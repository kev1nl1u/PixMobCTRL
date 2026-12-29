# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users

The owner: an unlabeled Coldplay Music of the Spheres PixMob wristband, a Xiaomi Mi 11 with an IR blaster, and music played by Symfonium from a self-hosted Navidrome library. While a Coldplay song plays, they point the phone at the wristband to relive the concert light show, and they program sequences of their own.

The owner wants the app open to anyone with a Coldplay PixMob wristband and an Android phone with an IR blaster. Most of them listen on Spotify and will not program anything.

## Product Purpose

The phone becomes the concert's light controller: a Coldplay song plays and the wristband lights up in sync, following the song's position through pauses, seeks and track changes. Success is picking a song and watching the wristband follow it with nothing else to touch.

## Positioning

The wristband's firmware (0x02) keeps no standalone light loops, so the phone streams every frame live. A show is a timeline of cues on the song position, kept in sync with the music app's own playback. Shows are bundled (six Coldplay songs, timed on the studio versions) or recorded by pressing light buttons over the song.

## Operating Context

A room, often dim. The phone is held or propped within a few meters of the wristband, pointing at it, with the screen kept on during a show. Music comes from Symfonium, followed the way Android Auto connects, or from Spotify, which broadcasts what it plays once an option in its settings is on; neither needs a special permission. With another app in front the lights go on, under a notification that stops them. The app is a sideloaded debug build: Play Protect blocks sideloaded apps that declare notification listeners, accessibility services or SMS access.

## Capabilities and Constraints

- Pages requested by the owner: the song playing with its show and track controls (drag to seek, previous and next); a dedicated page to pick or search a Coldplay song by hand, which then starts in the music app with its show; a dedicated page for manual light control, simple or advanced; a settings page holding Import and Share of show files.
- Shows: Yellow, Higher Power, A Sky Full of Stars, Viva la Vida, Fix You, My Universe bundled as JSON (`app/src/main/assets/shows`); user shows saved in app storage; import and share as JSON.
- Cues: hold, off, flash, effects (strobe, pulse, rainbow, police, twinkle, fire, confetti, glow), raw PixMob commands; each can target a wristband channel (the protocol's group, 0 = all). A show that lists its channels gives each one lights of its own over the lights for all.
- Recording: punch-in over a playing song with the light buttons; the rest of the show stays.
- Music: follows any app whose media browser service accepts others (Symfonium does), and Spotify through its broadcasts; asks Symfonium for a song through its broadcast API, Spotify through the song's link or a search; play, pause, previous, next, and seek except on Spotify.
- Manual light control: color, attack, sustain, release, chance, channel; Flash, Hold, Off; live effects with BPM and tap tempo; firmware identification, channel scan, raw IR send and decode, log.
- Hardware facts: one IR frame takes about 44 ms; holds are resent every 1.5 s; a frame that lands while the wristband fades is lost; power-on loops never replay on this wristband.
- Terms: show, cue, hold, flash, effect, channel.
- UI language: English and Italian.

## Brand Commitments

Repository and app label PixMobCTRL, package `in.lkev.irsender`. The icon is the wristband as drawn on the owner's site. No Coldplay or PixMob branding assets are bundled.

## Evidence on Hand

- Public concert IR capture (danielweidman, `datalog.txt`): the colors the Music of the Spheres show sends, e.g. yellow #CCAC00, magenta #CC0078, cyan-blue #00A4CC, orange #FCA008, amber #CC8004, white #CCCCCC.
- Song artwork exists only in the owner's music library, reachable through the music app's media session; none is bundled and none should be fabricated.
- The six bundled shows are the owner's app's own authored sequences, not the concert's (the real per-song sequences are not public).

## Product Principles

1. The song leads: the screen follows what is playing, and the light follows the song.
2. Hands off by default: picking a song is the only required action; manual control is one step away and never in the way.
3. The screen tells the truth: the wristband color shown is the color being sent.
4. One person, one wristband by default. Channels light several wristbands differently, as the owner asked; no venue or multi-user features beyond them until asked.
