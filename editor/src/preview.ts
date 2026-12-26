// What the wristband shows at a moment of the show, following the app's effects and envelopes.
import { type Clip, type EffectName, MIN_STEP_MS, STEPS_PER_BEAT, confettiColors, end, fadeOutOf, flashLength, laneOf, nearestTime } from './model'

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
  switch (c.effect) {
    case 'strobe':
      return mix(BLACK, own, envelope(phase, 0, nearestTime(period / 3), 32))
    case 'pulse': {
      const ramp = nearestTime((period * 2) / 5)
      return mix(BLACK, own, envelope(phase, ramp, 32, ramp))
    }
    case 'rainbow': {
      const fade = nearestTime(period / 2)
      return fade > 0 && phase < fade ? mix(hue((step - 1) * 30), hue(step * 30), phase / fade) : hue(step * 30)
    }
    case 'police':
      return mix(BLACK, step % 2 === 0 ? RED : BLUE, envelope(phase, 0, nearestTime(period / 2), 32))
    case 'fire': {
      const flame: RGB = [252, Math.floor(chance(c.id, step) * 32) * 4, 0]
      return mix(BLACK, flame, envelope(phase, 96, nearestTime(period / 2), 96))
    }
    case 'confetti': {
      const list = confettiColors(c)
      const flash = list.length ? rgb(list[step % list.length]) : hue(Math.floor(chance(c.id, step) * 12) * 30)
      return mix(BLACK, flash, envelope(phase, 0, nearestTime(period / 3), 96))
    }
    case 'twinkle':
    case 'glow': {
      // each step lights a wristband by chance; an envelope can outlast several steps
      const [odds, a, s, r] = c.effect === 'twinkle' ? [0.16, 32, 96, 192] : [0.32, 960, 192, 960]
      const span = Math.ceil((a + s + r) / period)
      let level = 0
      for (let k = step; k >= Math.max(0, step - span); k--) {
        if (chance(c.id, k) < odds) level = Math.max(level, envelope(local - k * period, a, s, r))
      }
      return mix(BLACK, own, level)
    }
  }
}

function lightColor(c: Clip, t: number, before: RGB): RGB {
  if (c.kind === 'effect') return effectColor(c, t)
  const own = rgb(c.color)
  const shown = (u: number) => (c.fade > 0 && u - c.start < c.fade ? mix(before, own, (u - c.start) / c.fade) : own)
  // the fade-out starts from whatever the hold shows by then, a fade-in included
  const out = fadeOutOf(c)
  const from = end(c) - out
  return out > 0 && t >= from ? mix(shown(from), BLACK, (t - from) / out) : shown(t)
}

/** The color at [t] ms for [clips], ordered by start. */
export function colorAt(clips: Clip[], t: number): RGB {
  let base = BLACK
  let previous: Clip | undefined
  for (const c of clips) {
    if (laneOf(c) !== 'lights' || c.start > t) continue
    if (t < end(c)) {
      const before = previous && end(previous) >= c.start - 20 ? lightColor(previous, end(previous) - 1, BLACK) : BLACK
      base = lightColor(c, t, before)
    } else {
      previous = c
    }
  }
  let flash: Clip | undefined
  for (const c of clips) {
    if (c.kind === 'flash' && c.start <= t && t < c.start + flashLength(c) && chance(c.id, -1) * 100 < c.chance) flash = c
  }
  if (!flash) return base
  return mix(base, rgb(flash.color), envelope(t - flash.start, flash.attack, flash.sustain, flash.release))
}
