// Show model: what the editor edits, and the app's show format it reads and writes.

/** Attack, sustain and release the wristband supports, in ms. */
export const TIMES = [0, 32, 96, 192, 480, 960, 2400, 3840] as const
export const CHANCES = [100, 88, 67, 50, 32, 16, 10, 4] as const
export const EFFECTS = ['strobe', 'pulse', 'rainbow', 'police', 'twinkle', 'fire', 'confetti', 'glow'] as const
export type EffectName = (typeof EFFECTS)[number]

export const EFFECT_LABELS: Record<EffectName, string> = {
  strobe: 'Strobo',
  pulse: 'Pulse',
  rainbow: 'Arcobaleno',
  police: 'Polizia',
  twinkle: 'Scintille',
  fire: 'Fuoco',
  confetti: 'Coriandoli',
  glow: 'Bagliore',
}

/** Steps per beat of each effect, as in the app. */
export const STEPS_PER_BEAT: Record<EffectName, number> = {
  strobe: 1, pulse: 1, rainbow: 1, police: 2, twinkle: 4, fire: 2, confetti: 2, glow: 1,
}
export const MIN_STEP_MS = 120

/** The app's presets, then the colors the Music of the Spheres show sends. */
export const PRESETS = [
  '#FC0000', '#FC6000', '#FCC000', '#00FC00', '#00FCFC', '#0000FC', '#8000FC', '#FC40A0', '#FCFCFC',
  '#CCAC00', '#CC0078', '#00A4CC', '#FCA008', '#CC8004', '#CCCCCC',
] as const

export type ClipKind = 'hold' | 'effect' | 'flash'
export type Lane = 'lights' | 'flashes'

export interface Clip {
  id: string
  kind: ClipKind
  /** ms from the start of the song */
  start: number
  /** ms; a flash lasts its envelope */
  duration: number
  color: string
  /** hold: fade-in, one of TIMES */
  fade: number
  /** hold: fade-out over its last ms, one of TIMES */
  fadeOut: number
  effect: EffectName
  bpm: number
  /** effect: confetti's colors, flashed in turn; none = random hues */
  colors: string[]
  attack: number
  sustain: number
  release: number
  /** percent, one of CHANCES */
  chance: number
  /** wristband group, 0 = all */
  group: number
}

export interface Macro {
  id: string
  name: string
  length: number
  /** starts relative to the macro */
  clips: Clip[]
}

export interface SongMeta {
  title: string
  artist: string
  album: string
  durationMs: number
}

export interface Project {
  meta: SongMeta
  bpm: number
  /** ms of the first beat, for the grid */
  beatOffset: number
  clips: Clip[]
}

export const emptyProject = (): Project => ({
  meta: { title: '', artist: '', album: '', durationMs: 0 },
  bpm: 120,
  beatOffset: 0,
  clips: [],
})

export const laneOf = (c: Pick<Clip, 'kind'>): Lane => (c.kind === 'flash' ? 'flashes' : 'lights')

export const end = (c: Clip) => c.start + c.duration

let counter = 0
export const newId = () =>
  typeof crypto !== 'undefined' && 'randomUUID' in crypto ? crypto.randomUUID() : `c${Date.now().toString(36)}${(counter++).toString(36)}`

export const nearestTime = (ms: number) => TIMES.reduce((a, b) => (Math.abs(b - ms) < Math.abs(a - ms) ? b : a))
export const nearestChance = (p: number) => CHANCES.reduce((a, b) => (Math.abs(b - p) < Math.abs(a - p) ? b : a))

/** The longest of TIMES that fits in [ms]. */
export const floorTime = (ms: number) => TIMES.reduce<number>((a, b) => (b <= ms ? b : a), 0)

/** Most colors one confetti takes in turn. */
export const MAX_COLORS = 12

/** The colors a confetti flashes in turn, none for random hues; work saved before them has none. */
export const confettiColors = (c: Clip): string[] => (c.kind === 'effect' && c.effect === 'confetti' ? c.colors ?? [] : [])

/** A hold's fade-out, no longer than the hold; work saved before fade-outs has none. */
export const fadeOutOf = (c: Clip) => Math.min(c.fadeOut ?? 0, floorTime(c.duration))

/** The wristband keeps 6 bits per channel. */
export function snapColor(hex: string): string {
  const v = parseInt(hex.replace('#', ''), 16)
  const ch = (shift: number) => ((v >> shift) & 0xff) & 0xfc
  return '#' + [16, 8, 0].map((s) => ch(s).toString(16).padStart(2, '0')).join('').toUpperCase()
}

export const flashLength = (c: Pick<Clip, 'attack' | 'sustain' | 'release'>) => c.attack + c.sustain + c.release

export function makeClip(kind: ClipKind, start: number, color: string, opts: Partial<Clip> = {}): Clip {
  const base: Clip = {
    id: newId(),
    kind,
    start: Math.max(0, Math.round(start)),
    duration: 2000,
    color: snapColor(color),
    fade: 0,
    fadeOut: 0,
    effect: 'rainbow',
    bpm: 120,
    colors: [],
    attack: 0,
    sustain: 96,
    release: 480,
    chance: 100,
    group: 0,
  }
  const clip = { ...base, ...opts, id: opts.id ?? base.id }
  if (kind === 'flash') clip.duration = flashLength(clip)
  return clip
}

const byStart = (a: Clip, b: Clip) => a.start - b.start

/**
 * Lays [added] on the timeline the way an editor overwrites: lights already under an added light
 * are trimmed or split around it, and flashes stay as they are.
 */
export function place(clips: Clip[], added: Clip[]): Clip[] {
  const newLights = added.filter((c) => laneOf(c) === 'lights')
  let lights = clips.filter((c) => laneOf(c) === 'lights')
  for (const n of newLights) {
    const next: Clip[] = []
    for (const c of lights) {
      if (end(c) <= n.start || c.start >= end(n)) {
        next.push(c)
        continue
      }
      if (c.start < n.start) next.push({ ...c, duration: n.start - c.start, fadeOut: 0 })
      if (end(c) > end(n)) next.push({ ...c, id: newId(), start: end(n), duration: end(c) - end(n), fade: 0 })
    }
    lights = next
  }
  const flashes = clips.filter((c) => laneOf(c) === 'flashes')
  return [...lights, ...newLights, ...flashes, ...added.filter((c) => laneOf(c) === 'flashes')].sort(byStart)
}

/** Copies of [clips] cut to [start, stop], with starts relative to [start]. */
export function cut(clips: Clip[], start: number, stop: number): Clip[] {
  return clips
    .filter((c) => end(c) > start && c.start < stop)
    .map((c) => {
      if (c.kind === 'flash') return { ...c, id: newId(), start: c.start - start }
      const s = Math.max(c.start, start)
      const e = Math.min(end(c), stop)
      return { ...c, id: newId(), start: s - start, duration: e - s, fade: s === c.start ? c.fade : 0, fadeOut: e === end(c) ? c.fadeOut : 0 }
    })
    .filter((c) => c.kind === 'flash' ? c.start >= 0 && c.start < stop - start : c.duration > 0)
}

/** [clips] moved to start at [at], with fresh ids. */
export const stamp = (clips: Clip[], at: number) => clips.map((c) => ({ ...c, id: newId(), start: c.start + at }))

/** `m:ss.ss`, the app's way of writing times. */
export function formatAt(ms: number): string {
  const m = Math.floor(ms / 60000)
  return `${m}:${((ms % 60000) / 1000).toFixed(2).padStart(5, '0')}`
}

/** `m:ss,cc`: the same time written the Italian way, for people. */
export const formatTime = (ms: number) => formatAt(ms).replace('.', ',')

/** `2,4 s` */
export const formatSeconds = (ms: number, digits = 1) => `${(ms / 1000).toFixed(digits).replace('.', ',')} s`

/** `m:ss`, for durations shown to people. */
export function formatClock(ms: number): string {
  const s = Math.max(0, Math.floor(ms / 1000))
  return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`
}

export function parseAt(value: unknown): number {
  if (typeof value === 'number') return Math.round(value * 1000)
  if (typeof value !== 'string') throw new Error(`Tempo non valido: ${value}`)
  const parts = value.trim().split(':').map(Number)
  if (parts.some((p) => Number.isNaN(p)) || parts.length > 3) throw new Error(`Tempo non valido: ${value}`)
  return Math.round(parts.reduce((acc, p) => acc * 60 + p, 0) * 1000)
}

type Cue = Record<string, unknown>

/** The show as the app imports it: a list with one show of hold, effect, off and flash cues. */
export function toShow(p: Project): Cue[] {
  const cues: { at: number; order: number; cue: Cue }[] = []
  const lights = p.clips.filter((c) => laneOf(c) === 'lights').sort(byStart)
  const group = (c: Clip) => (c.group ? { group: c.group } : {})
  lights.forEach((c, i) => {
    const color = snapColor(c.color)
    const colors = confettiColors(c).map(snapColor)
    const cue: Cue =
      c.kind === 'hold'
        ? { type: 'hold', color, ...(c.fade ? { fade: c.fade } : {}) }
        : { type: 'effect', effect: c.effect, color, bpm: c.bpm, ...(colors.length ? { colors } : {}) }
    cues.push({ at: c.start, order: 1, cue: { at: formatAt(c.start), ...cue, ...group(c) } })
    const out = c.kind === 'hold' ? fadeOutOf(c) : 0
    const next = lights[i + 1]
    // a fade-out is an off fading from the hold, timed to end dark with the hold
    if (out) cues.push({ at: end(c) - out, order: 1.5, cue: { at: formatAt(end(c) - out), type: 'off', fade: out, ...group(c) } })
    // a light ends dark, unless the next one starts right where it ends
    else if (!next || next.start > end(c) + 20) cues.push({ at: end(c), order: 0, cue: { at: formatAt(end(c)), type: 'off', ...group(c) } })
  })
  for (const c of p.clips.filter((x) => x.kind === 'flash')) {
    cues.push({
      at: c.start,
      order: 2,
      cue: {
        at: formatAt(c.start),
        type: 'flash',
        color: snapColor(c.color),
        ...(c.attack !== 0 ? { attack: c.attack } : {}),
        ...(c.sustain !== 96 ? { sustain: c.sustain } : {}),
        ...(c.release !== 480 ? { release: c.release } : {}),
        ...(c.chance !== 100 ? { chance: c.chance } : {}),
        ...group(c),
      },
    })
  }
  cues.sort((a, b) => a.at - b.at || a.order - b.order)
  const show: Cue = { title: p.meta.title.trim(), artist: p.meta.artist.trim() }
  if (p.meta.album.trim()) show.album = p.meta.album.trim()
  if (p.meta.durationMs > 0) show.duration = formatClock(p.meta.durationMs)
  show.bpm = Math.round(p.bpm)
  show.cues = cues.map((c) => c.cue)
  return [show]
}

export interface Imported {
  project: Project
  skipped: number
}

/** A show from the app's JSON (a list of shows or one show): its lights become clips. */
export function fromShow(text: string): Imported {
  const parsed = JSON.parse(text)
  const show = (Array.isArray(parsed) ? parsed[0] : parsed) as Cue | undefined
  if (!show || typeof show !== 'object') throw new Error('Nessuno show nel file')
  const durationMs = show.duration != null ? parseAt(show.duration) : 0
  const bpm = typeof show.bpm === 'number' ? show.bpm : 120
  const raw = Array.isArray(show.cues) ? (show.cues as Cue[]) : []
  const cues = raw.map((c): Cue & { ms: number } => ({ ...c, ms: parseAt(c.at) })).sort((a, b) => a.ms - b.ms)
  const bases = cues.filter((c) => c.type === 'hold' || c.type === 'off' || c.type === 'effect')
  const last = Math.max(durationMs, ...cues.map((c) => c.ms + 1000))
  const clips: Clip[] = []
  let skipped = 0
  bases.forEach((c, i) => {
    if (c.type === 'off') return
    const next = bases[i + 1]
    let stop = next?.ms ?? last
    let fadeOut = 0
    // an off fading after a hold is that hold's fade-out, as far as the next light lets it run
    if (c.type === 'hold' && next?.type === 'off' && Number(next.fade) > 0) {
      fadeOut = floorTime(Math.min(nearestTime(Number(next.fade)), (bases[i + 2]?.ms ?? Infinity) - next.ms))
      stop = next.ms + fadeOut
    }
    if (stop <= c.ms) return
    const color = typeof c.color === 'string' ? c.color : '#FCFCFC'
    const group = typeof c.group === 'number' ? c.group : 0
    clips.push(
      c.type === 'hold'
        ? makeClip('hold', c.ms, color, { duration: stop - c.ms, fade: nearestTime(Number(c.fade ?? 0)), fadeOut, group })
        : makeClip('effect', c.ms, color, {
            duration: stop - c.ms,
            effect: EFFECTS.includes(c.effect as EffectName) ? (c.effect as EffectName) : 'rainbow',
            bpm: typeof c.bpm === 'number' ? c.bpm : bpm,
            colors: Array.isArray(c.colors)
              ? c.colors.filter((x): x is string => typeof x === 'string' && /^#?[0-9a-f]{6}$/i.test(x)).map(snapColor).slice(0, MAX_COLORS)
              : [],
            group,
          }),
    )
  })
  for (const c of cues) {
    if (c.type === 'flash') {
      clips.push(
        makeClip('flash', c.ms, typeof c.color === 'string' ? c.color : '#FCFCFC', {
          attack: nearestTime(Number(c.attack ?? 0)),
          sustain: nearestTime(Number(c.sustain ?? 96)),
          release: nearestTime(Number(c.release ?? 480)),
          chance: nearestChance(Number(c.chance ?? 100)),
          group: typeof c.group === 'number' ? c.group : 0,
        }),
      )
    } else if (c.type !== 'hold' && c.type !== 'off' && c.type !== 'effect') {
      skipped++
    }
  }
  return {
    project: {
      meta: {
        title: String(show.title ?? ''),
        artist: String(show.artist ?? ''),
        album: String(show.album ?? ''),
        durationMs,
      },
      bpm,
      beatOffset: 0,
      clips: clips.sort(byStart),
    },
    skipped,
  }
}

export function fileName(meta: SongMeta) {
  const name = [meta.artist.trim(), meta.title.trim()].filter(Boolean).join(' - ') || 'Show'
  return name.replace(/[\\/:*?"<>|]/g, '_') + '.json'
}
