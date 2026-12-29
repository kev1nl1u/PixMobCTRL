---
name: PixMob show editor
description: The song's timeline fills the screen; every tool floats over it, in the app's unlit wristband plastic, lit only by the show's own colors.
colors:
  shell: "#121211"
  shell-low: "#171715"
  shell-container: "#1c1b19"
  shell-high: "#262522"
  shell-highest: "#302f2b"
  ink: "#eceae3"
  ink-muted: "#b9b6ac"
  ink-faint: "#8d8a81"
  outline: "#706d64"
  outline-soft: "#3b3934"
  led: "#f5f2e7"
  led-hot: "#ffffff"
  on-led: "#1c1b17"
  error: "#ffb4a6"
typography:
  display:
    fontFamily: "Archivo, system-ui, sans-serif"
    fontSize: "clamp(32px, 4vw, 48px)"
    fontWeight: 700
    lineHeight: 1.05
    letterSpacing: "-0.025em"
    fontVariation: "'wdth' 125"
  headline:
    fontFamily: "Archivo, system-ui, sans-serif"
    fontSize: "24px"
    fontWeight: 700
    letterSpacing: "-0.02em"
    fontVariation: "'wdth' 125"
  title:
    fontFamily: "Archivo, system-ui, sans-serif"
    fontSize: "20px"
    fontWeight: 600
  brand:
    fontFamily: "Archivo, system-ui, sans-serif"
    fontSize: "14px"
    fontWeight: 600
    letterSpacing: "-0.01em"
    fontVariation: "'wdth' 110"
  body-large:
    fontFamily: "Archivo, system-ui, sans-serif"
    fontSize: "16px"
    fontWeight: 400
    lineHeight: 1.45
  body:
    fontFamily: "Archivo, system-ui, sans-serif"
    fontSize: "14px"
    fontWeight: 400
    lineHeight: 1.45
  readout:
    fontFamily: "Archivo, system-ui, sans-serif"
    fontSize: "15px"
    fontWeight: 600
    fontFeature: "'tnum'"
  label:
    fontFamily: "Archivo, system-ui, sans-serif"
    fontSize: "12px"
    fontWeight: 600
  canvas-label:
    fontFamily: "Archivo, system-ui, sans-serif"
    fontSize: "11px"
    fontWeight: 600
rounded:
  pill: "999px"
  dock: "28px"
  dialog: "24px"
  panel: "20px"
  popover: "16px"
  menu: "14px"
  row: "12px"
  field: "10px"
  item: "9px"
  inline: "8px"
  clip: "6px"
  flash: "4px"
spacing:
  xs: "4px"
  sm: "8px"
  md: "12px"
  lg: "16px"
  xl: "24px"
components:
  button:
    backgroundColor: "{colors.shell-container}"
    textColor: "{colors.ink}"
    typography: "{typography.body}"
    rounded: "{rounded.pill}"
    padding: "0 16px"
    height: "40px"
  button-hover:
    backgroundColor: "{colors.shell-high}"
  button-primary:
    backgroundColor: "{colors.led}"
    textColor: "{colors.on-led}"
    rounded: "{rounded.pill}"
    padding: "0 16px"
    height: "40px"
  button-primary-hover:
    backgroundColor: "{colors.led-hot}"
  button-quiet-hover:
    backgroundColor: "{colors.shell-high}"
  icon-button:
    textColor: "{colors.ink}"
    rounded: "{rounded.pill}"
    size: "40px"
  play-button:
    backgroundColor: "{colors.led}"
    textColor: "{colors.on-led}"
    rounded: "{rounded.pill}"
    size: "48px"
  chip:
    textColor: "{colors.ink-muted}"
    rounded: "{rounded.pill}"
    padding: "0 12px"
    height: "32px"
  segmented:
    backgroundColor: "{colors.shell}"
    rounded: "{rounded.pill}"
    padding: "3px"
  segmented-on:
    backgroundColor: "{colors.led}"
    textColor: "{colors.on-led}"
    rounded: "{rounded.pill}"
    height: "32px"
  swatch:
    rounded: "{rounded.pill}"
    size: "24px"
  field:
    backgroundColor: "{colors.shell}"
    textColor: "{colors.ink}"
    rounded: "{rounded.field}"
    padding: "0 10px"
    height: "34px"
  floating-panel:
    backgroundColor: "{colors.shell-container}"
    textColor: "{colors.ink}"
    rounded: "{rounded.panel}"
  dock:
    backgroundColor: "{colors.shell-container}"
    rounded: "{rounded.dock}"
    padding: "8px 12px"
  menu:
    backgroundColor: "{colors.shell-high}"
    textColor: "{colors.ink}"
    rounded: "{rounded.menu}"
    padding: "6px"
  menu-item-hover:
    backgroundColor: "{colors.shell-highest}"
    rounded: "{rounded.item}"
    height: "36px"
  toast:
    backgroundColor: "{colors.shell-highest}"
    textColor: "{colors.ink}"
    rounded: "{rounded.menu}"
    padding: "12px 16px"
  dialog:
    backgroundColor: "{colors.shell-container}"
    textColor: "{colors.ink}"
    rounded: "{rounded.dialog}"
    width: "min(560px, calc(100% - 32px))"
---

# Design System: PixMob show editor

## Overview

**Creative North Star: "Braccialetto acceso"**

The editor is the Android app's world carried to a desk: the wristband's unlit plastic is the ground, LED white is the one interface accent, and every other color on screen belongs to the show being written. The song's timeline owns the whole viewport. Tools do not get panels of their own; they float over the timeline in molded, solid plastic and keep off the lanes where the lights are laid.

The shell is dark because lights are judged the way the wristband shows them in a dim room, so there is one dark scheme and no light mode. Chrome stays neutral and quiet so that a red hold reads as red. The one place the chrome takes color is the dock while the song plays, which borrows a tint of the light at the playhead, as the app's chrome does from its Ramp. The signature object is the wristband preview: a frosted shell drawn on canvas, lit by its four LEDs, playing the color at the playhead.

Rejected: the panel-boxed editor where sidebars, inspectors and toolbars eat the workspace; glass and blur chrome; any interface accent hue besides LED white.

**Key Characteristics:**
- The timeline fills the workspace edge to edge; everything else floats.
- Warm near-black shell tones in five steps of tonal elevation, copied from the app.
- LED white for primary actions, the active tool, the playhead and selections.
- Archivo variable throughout, expanded on the width axis for the song title and the welcome heading.
- Pills for controls, molded 20px corners for floating panels.
- Italian copy and the Italian way of writing times.

## Colors

A warm, almost-black plastic neutral ramp with a single cream LED white; hue is reserved for the show.

### Primary
- **LED White** (#f5f2e7): the only interface accent. Primary buttons, the play button, the pressed segment of the tool switch, the selected swatch ring, focus outlines, the playhead, the selection outline and resize grips on clips, the viewport outline in the overview strip, the drop-zone border.
- **LED Hot** (#ffffff): hover state of LED White surfaces only (primary button, play button), the LED turned up.
- **On LED** (#1c1b17): text and icons on LED White.

### Neutral
- **Shell** (#121211): page and timeline ground, the top bar, field and segmented-control wells, the canvas background. Equals the app's `shell`.
- **Shell Low** (#171715): the Lights lane band, focused song fields.
- **Shell Container** (#1c1b19): floating panels, the dock, dialogs, default buttons, the overview strip track. Equals the app's `shell_container`.
- **Shell High** (#262522): menus, hover fills, effect-clip ground, cover placeholders.
- **Shell Highest** (#302f2b): toasts, menu item hover, badges.
- **Ink** (#eceae3): primary text and icons.
- **Ink Muted** (#b9b6ac): secondary text, labels, artist, unselected chips and segments.
- **Ink Faint** (#8d8a81): tertiary text, ruler labels, lane names, keyboard hints, placeholders. The editor's one addition to the app's palette.
- **Outline** (#706d64): hover and focus borders on fields and buttons, the custom-color dashed ring, key caps.
- **Outline Soft** (#3b3934): resting borders, dividers, lane separators, ruler ticks.
- **Error** (#ffb4a6): error text and the error toast border (at 50% alpha).

### Show colors
The fifteen presets in `src/model.ts` `PRESETS` are the app's presets plus the colors the Music of the Spheres show uses: #FC0000, #FC6000, #FCC000, #00FC00, #00FCFC, #0000FC, #8000FC, #FC40A0, #FCFCFC, #CCAC00, #CC0078, #00A4CC, #FCA008, #CC8004, #CCCCCC. They are content, not chrome, and never become interface tokens.

### Named Rules
**The One LED Rule.** LED White is the only accent the interface owns; every other hue on screen comes from a clip, a swatch, the overview strip or the preview. Audit test: hide the show and the screen is neutral except for LED White.

**The Six-Bit Rule.** Every color a show carries is snapped to 6 bits per channel (`snapColor`, each channel masked with `0xfc`), because that is all the wristband holds. Presets are written already snapped (FC, not FF), and the custom color picker snaps what it returns.

**The Borrowed Light Rule.** Chrome takes color from the show in one place only: while the song plays, the dock mixes 16% of the light at the playhead (`--live`, written by the preview) into Shell Container, eased over 240ms. Stopped, it returns to Shell Container. Nothing else tints.

## Typography

**Font:** Archivo variable (self-hosted `/fonts/archivo-variable.woff2`, weights 100 to 900, width 62% to 125%), falling back to system-ui. One family for everything, including the canvas, which sets `Archivo, system-ui, sans-serif` by name. The width axis is the display device: expanded to 125% for the song title and the welcome heading, 110% for the brand mark, normal everywhere else.

### Hierarchy
- **Display** (700, clamp(32px, 4vw, 48px), line-height 1.05, -0.025em, width 125%, balanced wrap): the welcome heading of the empty state only.
- **Headline** (700, 24px, -0.02em, width 125%): the editable song title in the top bar; 20px under 900px.
- **Title** (600, 20px): dialog headings.
- **Brand** (600, 14px, -0.01em, width 110%): the product name in the top bar.
- **Body Large** (400, 16px): welcome copy (measure 46ch) and the artist field.
- **Body** (400, 14px, line-height 1.45): the root size; buttons and panel titles set it at 600.
- **Readout** (600, 15px, tabular figures): the dock's time and duration; duration in Ink Faint at 500.
- **Label** (600, 12px, Ink Muted): field labels, badges, stage times, menu section labels, macro meta.
- **Canvas Label** (600 or 500, 11px, Ink Faint): lane names and ruler times drawn on the timeline; clip handles use 600 12px in LED White.

Every number a person reads uses `.num` (tabular figures) so readouts do not jitter while the song plays.

### Named Rules
**The Italian Time Rule.** Times shown to people are written the Italian way, with a decimal comma: `m:ss,cc` from `formatTime`, `2,4 s` from `formatSeconds`, `m:ss` for durations from `formatClock` (all in `src/model.ts`). `formatAt` (`m:ss.ss`) is the app's file format and appears only in the export, never on screen.

## Layout

The screen is a two-row grid: a slim top bar (10px 16px padding, Outline Soft bottom border) and the workspace, which the timeline canvas fills completely (`position: absolute; inset: 0`). The page never scrolls.

The timeline, top to bottom: the ruler (30px), the overview strip (18px, the whole song with the part on screen outlined), the waveform band, the Lights lane (about 42% of the usable height, at least 110px), the Flashes lane (16%, 72 to 112px), and the dock's height plus 32px left free at the bottom. The waveform band keeps at least 210px (`WAVE_MIN`), because it is where the floating panels live. `Timeline.tsx` writes the top of the lanes to `--lanes-top` on the workspace on every layout change.

Floating placement, all at a 16px gutter from the workspace edges and 54px from its top (below the ruler and overview):
- **Macros** at the top left, 256px wide (220px under 900px), collapsible to its header.
- **Wristband preview** at the top right, 248px wide (180px under 900px).
- **Inspector** docked between them, 668px wide, right edge 280px from the right; 548px under 1280px; under 1180px it anchors 288px from the left at 340px wide.
- Macros and inspector cap their height at `calc(var(--lanes-top) - 62px)` and scroll inside.
- **Dock** centered at the bottom, 16px up, as wide as its content up to the workspace minus 32px, on two rows under 1240px (1340px with the effect list), colors on the second.
- **Context menu** and **toasts** are transient; the toast sits centered above the dock.

**Advanced mode** (the **Avanzata** toggle in the top bar) gives the lanes a row for all wristbands and one per channel, each 28 to 180px tall, with its lights over a slimmer band of flashes. The rows' names stand beside them in a 136px column that belongs to the timeline, and 30px under the last row hold the button that adds one.

Inspector fields run in four columns, then three under 1280px, then two under 1180px. Spacing steps are 4, 8, 12, 16 and 24px, with 6px and 10px for tight control gaps inside the dock and fields.

Breakpoints: 1340px and 1240px (dock on two rows), 1279px (inspector three columns), 1200px (quiet top-bar buttons become icon-only), 1179px (inspector moves left, two columns), 900px (smaller preview and macros, shorter title, artist hidden), 700px (the empty state says a large screen and a mouse are needed), 560px (brand hidden, Export becomes icon-only).

### Named Rules
**The Waveform Band Rule.** Floating panels live only in the waveform band, above `--lanes-top`; the dock lives only in its reserved room at the bottom. Nothing persistent ever covers the Lights or Flashes lanes. Audit test: with every panel open, every light on screen is still visible and clickable.

**The Timeline Owns the Screen Rule.** No sidebar, no docked toolbar column, no panel that pushes the timeline narrower. The channels' names in advanced mode are part of it, as the ruler is. A new tool floats in the waveform band or joins the dock.

## Elevation & Depth

Depth is tonal first: the five shell steps rise from Shell (ground) through Shell Container (floating panels, dock, dialogs) to Shell High (menus) and Shell Highest (toasts), each layer one step lighter than what it sits on, with a 1px Outline Soft border. Floating surfaces add one soft, ambient shadow so they read as molded plastic hovering over the timeline. Panels are solid; nothing uses `backdrop-filter`.

**Shadow Vocabulary**
- **Float** (`0 14px 36px rgb(0 0 0 / 0.5), 0 2px 8px rgb(0 0 0 / 0.35)`): every floating panel, the dock, menus, dialogs and toasts. It is the only shadow.
- **Swatch ring** (`inset 0 0 0 1px rgb(255 255 255 / 0.12)`; selected: `0 0 0 2px var(--shell), inset 0 0 0 1px rgb(0 0 0 / 0.2)` with an LED White border): a hairline that keeps dark swatches visible on the dark dock, and the gap ring of the selected one.
- **Dialog scrim** (`rgb(0 0 0 / 0.55)`): the native dialog backdrop.

**Layers** (`--z-*`): the timeline canvas at the base, the empty state at 1, floating panels at 10 (`--z-float`), the drop-zone outline at 20 (`--z-popover`), toasts at 25 (`--z-toast`), the context menu at 30 (`--z-menu`). Dialogs open with `showModal()` in the browser's top layer, above all of these.

### Named Rules
**The Solid Plastic Rule.** Floating panels are opaque Shell Container with the Float shadow, never translucent or blurred: the waveform behind them is not meant to show through. The frosted look belongs to the wristband preview's canvas alone.

## Shapes

Controls are pills (999px): buttons, icon buttons, the play button, chips, the segmented tool switch and its segments, swatches, badges, example-show chips. Containers are molded with generous radii that shrink with the container's size: the dock 28px, dialogs 24px, floating panels 20px, the tempo popover 16px, menus, toasts and the preview canvas 14px, macro rows and search results 12px, fields 10px, menu items 9px, inline title fields and covers 8px, key caps 6px. On the timeline, lights are rounded rectangles at 6px (the selection outline at 7px), flashes at 4px, the macro thumbnail strip at 3px.

Borders are 1px, Outline Soft at rest and Outline on hover or focus. The custom-color control is the one dashed ring (1px dashed Outline), marking "any color" against the solid preset dots. The drop zone is a 2px dashed LED White outline at 24px radius, 12px inside the workspace.

## Components

### Buttons
Pill-shaped plastic keys. Default: Shell Container fill, Outline Soft border, Ink text at 600, 40px high, 16px side padding, 8px gap to a 20px icon. Hover: Shell High fill, Outline border. Active: nudged down 1px. Disabled: 45% opacity. **Primary** (Export, Open song): LED White fill and border, On LED text; hover LED Hot. **Quiet** (top-bar actions): transparent until hovered, then Shell High. Transitions run 160ms on the shared ease.

### Icon buttons
40px circles (32px inside macro rows), transparent, Ink icon; hover Shell High; disabled 40%. Icons are Material Symbols Outlined paths (`src/iconPaths.ts`) rendered as inline SVG by `Icon.tsx`, 20px by default, `fill: currentColor`.

### Play button
The dock's 48px LED White circle with an On LED play or pause glyph. Hover LED Hot; active scales to 0.96.

### Chips and the tool switch
Chips (speed, tempo) are 32px pills, transparent with an Outline Soft border and Ink Muted 13px 600 text, turning Ink with an Outline border on hover. The tool switch (Luce, Effetto, Flash) is a segmented pill: a Shell well with 3px padding holding 32px segments; the pressed segment is LED White with On LED text, the others Ink Muted.

### Swatches
24px color dots in the dock, 4px apart, each with a 1px inner hairline. Hover scales to 1.12. Selected: LED White 2px border with a Shell gap ring. The custom color follows as a 26px dashed ring with a plus.

### Fields
34px (40px in dialogs), Shell well, Outline Soft border, 10px radius, 10px side padding; hover Outline. Selects carry their own chevron drawn in Ink Muted. Labels sit 4px above in the Label style. The color field pairs a 34px color dot with the snapped hex.
An effect's colors replace it: 28px dots in their order, 8px apart, each changed by a click and removed by an 18px Shell Highest close badge that shows on hover or focus, then a 28px dashed plus ring that opens the presets as dock swatches below. Strobe, pulse, twinkle, glow and police keep their last dot; the rainbow, fire and confetti can go without, and a note then says what they show. The field spans two columns, or the whole row under 1280px.

### Floating panel
Shell Container, Outline Soft border, 20px radius, Float shadow, absolutely placed in the waveform band. Header: 600 title, optional count badge (Shell Highest pill, 12px), actions at the right, 10px 10px 6px 16px padding. Used by the macro list, the inspector and the wristband preview.

### Dock (signature)
A 28px-radius floating pill bar at the bottom center: play, time readout, speed and tempo chips, the tool switch, the swatches, zoom, separated by 1px by 28px Outline Soft dividers. While playing it takes the Borrowed Light tint.

### Wristband preview (signature)
A 248px floating panel holding a 124px canvas at 14px radius: the color at the playhead as a flat field, four radial LED glows whose strength follows the light's level, a 16% film grain, and a dark vignette at the edges, drawn as the app's Show screen draws it. Under it, the current time and the duration in the Label style with tabular figures. Flashes play over the lights by the rules the guide page explains (`colorAt` in `src/preview.ts`).

### Timeline lanes (signature)
Drawn on one canvas. The **ruler** carries Ink Faint 11px times (`m:ss`, plus tenths when zoomed in) on Outline Soft ticks. The **overview strip** shows every clip of the whole song in its own color on a Shell Container track, with the visible part outlined in LED White at 80% and the playhead as a 2px LED White bar; dragging it jumps anywhere. The **waveform** draws played peaks in Ink at 62% and unplayed peaks in Ink Muted at 32%. Beats show as 1px lines, every fourth brighter. Past the song's end the lanes dim under 35% black.

The **Lights lane** (Shell Low) holds holds and effects as 6px-radius blocks: holds in their color, with a fade-in drawn as a dark gradient over the start and a fade-out as one over the end; effects as 3px stripes every 6px of their pattern on Shell High. A 22px **handle bar** runs along each light's top in its own color darkened to 42% (effects: near-black at 88%), carrying its length (and effect name) in 12px LED White; dragging the handle moves the light, the 7px **edges** resize it, and dragging its body selects a passage. The **Flashes lane** (#141413, between Shell and Shell Low) holds flashes as 4px-radius blocks at least 8px wide. Selected clips get a 2px LED White outline; selected lights add two 4px by 24px grips at their edges. A dragged range shades the lanes with LED White at 8% between two 60% edge lines. The **playhead** is a 2px LED White line with a downward triangle in the ruler.

**Channel rows** (advanced mode). The row in use is one shell step lighter, in the canvas and in its name, which turns from Ink Muted to Ink; new lights go there. Each name (600 12px) follows a 10px dot in the color its wristband shows at the playhead, and on hover, focus or use shows two 22px buttons: one changes the channel's number, one takes the row away. A channel's row also shows the lights for all at 16%, as what plays where it has none of its own. Dragging a light up or down changes its channel. The preview shows the wristband of the row in use, named between the two times under it.

**Snapping.** Moving, resizing, placing and inserting a macro pull to the nearest beat, clip edge or the playhead within 8px on screen; holding Alt places freely.

### Context menu
Shell High, 14px radius, 6px padding, at least 220px wide, Float shadow. Items are 36px rows at 9px radius with a 20px icon, 10px gap and a right-aligned Ink Faint shortcut; hover or focus Shell Highest; disabled 40%. The top bar's menu uses the same rows; its **Guida** item is a link that opens the guide page in a new tab. Groups split by an Outline Soft rule; a section can carry a Label-style caption.

### Toast
Shell Highest, 14px radius, Float shadow, 12px 16px padding, at most 420px, centered above the dock. Rises 8px in over 220ms. An error toast takes a 50% Error border. It is hidden while a menu or dialog is open, and never intercepts the pointer.

### Dialog
A native modal dialog: Shell Container, 24px radius, Outline Soft border, Float shadow, up to 560px, over a 55% black scrim. Head 18px 14px 6px 24px with a 20px title and a close icon button; body 8px 24px 24px with 14px gaps. Used for Navidrome search (44px covers at 8px radius in 12px-radius result rows), macro naming and the keyboard shortcuts list (key caps: Shell, Outline border, 6px radius, 12px).

### Empty state
Before a song loads, the workspace is a drop zone: the Display heading, Body Large copy, the primary and default buttons for the three ways in, and pill chips for the app's own shows, each with a 14px dot in the show's color.

### Guide page
`guida.html`, a second page of the same build, opened in a new tab so the show stays open. Unlike the editor it scrolls. A top bar holds the brand and an **Apri l'editor** pill link (36px, Outline Soft border, Ink Muted, Ink on hover). Below, a 760px column starts 56px down with the Display heading and a 17px Ink Muted lede at 58ch; sections sit 56px apart under 600 22px headings, with body text at 16px, line-height 1.6 and a 66ch measure, and list markers in Ink Faint.

Each example is a Shell Low box with an Outline Soft border at 14px radius, titled in 600 15px. It holds three strips beside a 96px column of labels in 600 12px Ink Faint, the last label in Ink Muted: Luci and Flash at 18px, Braccialetto at 34px, all at 6px radius. A time axis follows, every 0,5 s in 600 11px Ink Faint tabular figures, then a 14px Ink Muted caption. `colorAt` draws the strips from the lights alone, the flash alone and both together, so an example always shows what the preview does. Under 560px the gutters drop to 16px, the label column to 76px, and the keys stack. Both pages take their tokens from `src/tokens.css`.

## Do's and Don'ts

### Do:
- **Do** keep the timeline full-bleed and float every tool over it in the waveform band, above `--lanes-top`, with a 16px gutter and 54px from the top.
- **Do** use LED White (#f5f2e7) as the only interface accent, with LED Hot (#ffffff) for its hover.
- **Do** step elevation through the shell tones (#121211, #171715, #1c1b19, #262522, #302f2b) with a 1px Outline Soft (#3b3934) border and the single Float shadow.
- **Do** make controls pills (999px) and floating panels 20px molded corners.
- **Do** set every color a show carries to 6 bits per channel with `snapColor`, and take presets from `PRESETS`.
- **Do** write times on screen with `formatTime`, `formatSeconds` and `formatClock`, Italian decimal comma, tabular figures.
- **Do** keep the Italian UI copy and Archivo for every text, canvas labels included.
- **Do** collapse motion to 1ms under `prefers-reduced-motion: reduce` and keep the dock at Shell Container there.

### Don't:
- **Don't** add a sidebar, docked tool column or panel that narrows the timeline or covers the Lights and Flashes lanes.
- **Don't** introduce an interface hue: no colored primary, no colored links, no tinted chrome beyond the dock's 16% playback tint.
- **Don't** use `backdrop-filter`, translucency or blur on panels; they are solid plastic.
- **Don't** add a second shadow recipe or hard offset shadows.
- **Don't** show `m:ss.ss` with a decimal point to people; that is the export format.
- **Don't** use a light theme; lights are judged on the dark shell.
- **Don't** draw icons as text glyphs or emoji; use `Icon` with a path from `iconPaths.ts`.
