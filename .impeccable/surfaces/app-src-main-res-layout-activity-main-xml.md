---
version: 1
slug: "app-src-main-res-layout-activity-main-xml"
primary_target: "app/src/main/res/layout/activity_main.xml"
related_targets: ["app/src/main/java/in/lkev/irsender/MainActivity.kt"]
---

# App shell: Show, Canzoni, Manuale, Impostazioni

Scope: the whole Android app (Views/XML, Material 3). Mode: operate. Audience: one person, eyes on the wristband. Job: pick a Coldplay song and have wristband and screen light up in sync; seek and skip from the app. Constraints: PRODUCT.md; Import/Share in settings; no cue description text on the Show screen; simple UI; avoid extra taps. The quick-lights drawer was dropped after the owner saw it on the phone (it took too much room): Manual now opens in a Simple mode (color holds in one tap, Flash, Hold, Off, effect chips) with the old controls under Advanced, and Rec sits in Manual's top bar.

## Direction contract

THESIS: The phone becomes the wristband. The Show screen is the band's frosted shell lit from inside by its four LEDs in the color being sent, refusing the music-player default of an album-art square above controls.

OWN-WORLD: A live color field with four soft LED hotspots, molded-plastic grain and a hue-tinted edge falloff. Every chrome tone is a step of one ramp built from the light's stable color. Archivo throughout, expanded only for the song title. Molded 28dp top radius on the panel, pill controls, standard Material 3 components.

STORY: The app follows what Symfonium plays and lights band and screen together. The person watches the band, drags the track or skips. Canzoni starts any Coldplay song in one tap. Manuale holds hand control: Simple for one-tap lights, Advanced for envelope, tempo and tools, Rec in its bar; settings hold the music app and Import/Share.

FIRST VIEWPORT: Top 60% is the live field under a transparent top app bar (Show, settings). Song title in Archivo Expanded Bold about 44sp with the artist, bottom-left on the field. Below, the panel in the ramp's dark step: show strip, seek slider with times, previous, play/pause, next. Material navigation bar: Show, Canzoni, Manuale.

FORM: assigned direction, position 7 of 7 in the grounded list, seed:c03fee8038bbd66c. Raises: one tonal ramp as the only chrome tones (from the exposure record); strip blocks at exact duration, solid hold, hatched effect, tick flash (from labanotation); one time scale for every strip on Canzoni (from the botanical folio); the cue just started stays outlined until the next (from the gate board); every song shows its real strip, not a description (from claim-and-proof marketing).

FINISH: "unreviewed and undocumented is unfinished; this build ends with the finish review, the verdict, DESIGN.md, and every shipping raster carrying its provenance"

## Open decisions

- Final captures must come from the owner's phone: no emulator or device on the build server.
