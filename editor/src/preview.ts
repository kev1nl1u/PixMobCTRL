// What the wristband shows at a moment of the show, following the app's effects and envelopes.
import { type Clip, type EffectName, MIN_STEP_MS, STEPS_PER_BEAT, end, fadeOutOf, laneOf, nearestTime, turnColors } from './model'

export type RGB = [number, number, number]

const BLACK: RGB = [0, 0, 0]
const RED: RGB = [252, 0, 0]
const BLUE: RGB = [0, 0, 252]

export const rgb = (hex: string): RGB => {
  const v = parseInt(hex.replace('#', ''), 16)
  return [(v >> 16) & 255, (v >> 8) & 255, v & 255]
}

export const css = ([r, g, b]: RGB) => `rgb(${r}, ${g}, ${b})`

export const mix = (a: RGB, b: RGB, f: number): RGB => {
  const k = Math.min(1, Math.max(0, f))
  return [a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k]
}

/** Full saturation around the color wheel, on the 6-bit grid, as the app's hue(). */
export function hue(degrees: number): RGB {
  const h = ((degrees % 360) + 360) % 360
  const x = Math.floor(((h % 60) * 63) / 60) * 4
  switch (Math.floor(h / 60)) {
    case 0: return [252, x, 0]
    case 1: return [252 - x, 252, 0]
    case 2: return [0, 252, x]
    case 3: return [0, 252 - x, 252]
    case 4: return [x, 0, 252]
    default: return [252, 0, 252 - x]
  }
}

/** Same number for the same clip and step, so scrubbing shows the same sparkles. */
function chance(id: string, step: number): number {
  let h = 2166136261 ^ step
  for (let i = 0; i < id.length; i++) h = Math.imul(h ^ id.charCodeAt(i), 16777619)
  h = Math.imul(h ^ (h >>> 15), 2246822507)
  return ((h ^ (h >>> 13)) >>> 0) / 4294967296
}

/** Level 0..1 of an attack, sustain, release envelope [t] ms after it starts. */
function envelope(t: number, attack: number, sustain: number, release: number): number {
  if (t < 0) return 0
  if (t < attack) return t / attack
  if (t < attack + sustain) return 1
  if (release > 0 && t < attack + sustain + release) return 1 - (t - attack - sustain) / release
  return 0
}

export const stepMs = (effect: EffectName, bpm: number) => Math.max(Math.floor(60000 / Math.max(bpm, 1) / STEPS_PER_BEAT[effect]), MIN_STEP_MS)

function effectColor(c: Clip, t: number): RGB {
  const period = stepMs(c.effect, c.bpm)
  const local = t - c.start
  const step = Math.floor(local / period)
  const phase = local - step * period
  const own = rgb(c.color)
  const list = turnColors(c)
  /** Step [k]'s color from the list, if there is one. */
  const turn = (k: number): RGB | null => (list.length ? rgb(list[((k % list.length) + list.length) % list.length]) : null)
  switch (c.effect) {
    case 'strobe':
      return mix(BLACK, turn(step) ?? own, envelope(phase, 0, nearestTime(period / 3), 32))
    case 'pulse': {
      const ramp = nearestTime((period * 2) / 5)
      return mix(BLACK, turn(step) ?? own, envelope(phase, ramp, 32, ramp))
    }
    case 'rainbow': {
      const fade = nearestTime(period / 2)
      const at = (k: number) => turn(k) ?? hue(k * 30)
      return fade > 0 && phase < fade ? mix(at(step - 1), at(step), phase / fade) : at(step)
    }
    case 'police':
      return mix(BLACK, turn(step) ?? (step % 2 === 0 ? RED : BLUE), envelope(phase, 0, nearestTime(period / 2), 32))
    case 'fire': {
      const flame: RGB = turn(step) ?? [252, Math.floor(chance(c.id, step) * 32) * 4, 0]
      return mix(BLACK, flame, envelope(phase, 96, nearestTime(period / 2), 96))
    }
    case 'confetti': {
      const flash = turn(step) ?? hue(Math.floor(chance(c.id, step) * 12) * 30)
      return mix(BLACK, flash, envelope(phase, 0, nearestTime(period / 3), 96))
    }
    case 'twinkle':
    case 'glow': {
      // each step lights a wristband by chance; an envelope can outlast several steps
      const [odds, a, s, r] = c.effect === 'twinkle' ? [0.16, 32, 96, 192] : [0.32, 960, 192, 960]
      const span = Math.ceil((a + s + r) / period)
      let level = 0
      let color = own
      for (let k = step; k >= Math.max(0, step - span); k--) {
        if (chance(c.id, k) >= odds) continue
        const e = envelope(local - k * period, a, s, r)
        if (e > level) {
          level = e
          color = turn(k) ?? own
        }
      }
      return mix(BLACK, color, level)
    }
  }
}

/** [before] is what it comes in from, [after] what it fades out into. */
function lightColor(c: Clip, t: number, before: RGB, after: RGB): RGB {
  if (c.kind === 'effect') return effectColor(c, t)
  const own = rgb(c.color)
  const shown = (u: number) => (c.fade > 0 && u - c.start < c.fade ? mix(before, own, (u - c.start) / c.fade) : own)
  // the fade-out starts from whatever the hold shows by then, a fade-in included
  const out = fadeOutOf(c)
  const from = end(c) - out
  return out > 0 && t >= from ? mix(shown(from), after, (t - from) / out) : shown(t)
}

/** What row [group] shows at [t] ms, null where it has no light; [under] is what its lights cover. */
function rowAt(clips: Clip[], t: number, group: number, under: (t: number) => RGB): RGB | null {
  let shown: RGB | null = null
  let previous: Clip | undefined
  for (const c of clips) {
    if (laneOf(c) !== 'lights' || c.group !== group || c.start > t) continue
    if (t < end(c)) {
      const before = previous && end(previous) >= c.start - 20 ? lightColor(previous, end(previous) - 1, BLACK, under(end(previous))) : under(c.start - 1)
      shown = lightColor(c, t, before, under(end(c)))
    } else {
      previous = c
    }
  }
  return shown
}

/**
 * What the lights show at [t] ms on channel [group], flashes left out. Its own lights cover the
 * ones for all: they come in from them, and fade out into them as they stand at the end. An effect
 * for all takes over as soon as an own light fades out, and a light for all that starts just as an
 * own one ends comes in from it.
 */
function lightsAt(clips: Clip[], t: number, group: number): RGB {
  const all = (u: number) => rowAt(clips, u, 0, () => BLACK) ?? BLACK
  if (!group) return all(t)
  const effectAt = (u: number) => clips.find((c) => c.kind === 'effect' && c.group === 0 && c.start <= u && u < end(c))
  const own = clips.find((c) => c.kind === 'hold' && c.group === group && c.start <= t && t < end(c))
  const next = own && effectAt(end(own))
  if (own && next && t >= Math.max(next.start, end(own) - fadeOutOf(own))) return all(t)
  // effects count as black, the background their steps end on
  const shown = rowAt(clips, t, group, (u) => (effectAt(u) ? BLACK : all(u)))
  if (shown) return shown
  const light = clips.find((c) => c.kind === 'hold' && c.group === 0 && c.start <= t && t < Math.min(c.start + c.fade, end(c)))
  const was = light && clips.find((c) => laneOf(c) === 'lights' && c.group === group && !fadeOutOf(c) && Math.abs(end(c) - light.start) <= 20)
  return light && was ? lightColor(light, t, lightColor(was, end(was) - 1, BLACK, BLACK), BLACK) : all(t)
}

/**
 * The color at [t] ms on channel [group] for [clips], ordered by start; 0 is any channel without
 * lights of its own. The newest flash covers the lights all
 * through, and fades into them as they stand when it ends: a light that starts or changes under it
 * shows once it is over.
 */
export function colorAt(clips: Clip[], t: number, group = 0): RGB {
  const base = lightsAt(clips, t, group)
  let flash: Clip | undefined
  for (const c of clips) {
    if (c.kind === 'flash' && (!c.group || c.group === group) && c.start <= t && chance(c.id, -1) * 100 < c.chance) flash = c
  }
  if (!flash) return base
  const color = rgb(flash.color)
  const local = t - flash.start
  if (local < flash.attack) return mix(base, color, local / flash.attack)
  const from = flash.start + flash.attack + flash.sustain
  if (t < from) return color
  // the app fades a release of 0 at once
  const release = Math.max(flash.release, 32)
  const stop = from + release
  return t < stop ? mix(color, lightsAt(clips, stop, group), (t - from) / release) : base
}
