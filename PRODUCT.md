# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users

One person: an unlabeled Coldplay Music of the Spheres PixMob wristband, a Xiaomi Mi 11 with an IR blaster, and music played by Symfonium from a self-hosted Navidrome library. While a Coldplay song plays, they point the phone at the wristband to relive the concert light show, and they program sequences of their own.

## Product Purpose

The phone becomes the concert's light controller: a Coldplay song plays and the wristband lights up in sync, following the song's position through pauses, seeks and track changes. Success is picking a song and watching the wristband follow it with nothing else to touch.

## Positioning

The wristband's firmware (0x02) keeps no standalone light loops, so the phone streams every frame live. A show is a timeline of cues on the song position, kept in sync with the music app's own playback. Shows are bundled (six Coldplay songs, timed on the studio versions) or recorded by pressing light buttons over the song.

## Operating Context

A room, often dim. The phone is held or propped within a few meters of the wristband, pointing at it, with the screen kept on during a show. Music comes from Symfonium, followed the way Android Auto connects, with no special permission. The app is a sideloaded debug build: Play Protect blocks sideloaded apps that declare notification listeners, accessibility services or SMS access.

## Capabilities and Constraints

- Pages requested by the owner: the song playing with its show and track controls (drag to seek, previous and next); a dedicated page to pick a Coldplay song by hand, which then starts in Symfonium with its show; a dedicated page for manual light control; a settings page holding Import and Share of show files. Quick light buttons live in a drawer on the main screen.
- Shows: Yellow, Higher Power, A Sky Full of Stars, Viva la Vida, Fix You, My Universe bundled as JSON (`app/src/main/assets/shows`); user shows saved in app storage; import and share as JSON.
- Cues: hold, off, flash, effects (strobe, pulse, rainbow, police, twinkle, fire, confetti, glow), raw PixMob commands; each can target a wristband group (0 = all).
- Recording: punch-in over a playing song with the light buttons; the rest of the show stays.
- Music: follows any app exposing a media browser service (Symfonium accepts any app, Spotify refuses); asks Symfonium for a song through its broadcast API; play, pause, seek.
- Manual light control: color, attack, sustain, release, chance, group; Flash, Hold, Off; live effects with BPM and tap tempo; firmware identification, group scan, raw IR send and decode, log.
- Hardware facts: one IR frame takes about 44 ms; holds are resent every 1.5 s; power-on loops never replay on this wristband.
- Terms: show, cue, hold, flash, effect, group.
- Open: UI language. Strings are English today; the owner writes in Italian.

## Brand Commitments

Repository PixMobCTRL, app label "IR Sender", package `in.lkev.irsender`. No Coldplay or PixMob branding assets are bundled.

## Evidence on Hand

- Public concert IR capture (danielweidman, `datalog.txt`): the colors the Music of the Spheres show sends, e.g. yellow #CCAC00, magenta #CC0078, cyan-blue #00A4CC, orange #FCA008, amber #CC8004, white #CCCCCC.
- Song artwork exists only in the owner's music library, reachable through the music app's media session; none is bundled and none should be fabricated.
- The six bundled shows are the owner's app's own authored sequences, not the concert's (the real per-song sequences are not public).

## Product Principles

1. The song leads: the screen follows what is playing, and the light follows the song.
2. Hands off by default: picking a song is the only required action; manual control is one step away and never in the way.
3. The screen tells the truth: the wristband color shown is the color being sent.
4. One person, one wristband: no venue or multi-user features until asked.
