// Editor state: the project with undo history, selection, tools, the song and the macro library.
import { useSyncExternalStore } from 'react'
import type { Waveform } from './audio'
import { type Clip, type ClipKind, type EffectName, type Macro, type Project, emptyProject, withGroups } from './model'

export interface Range {
  start: number
  end: number
  /** the rows it crosses */
  groups: number[]
}

export interface Song {
  url: string
  key: string
  waveform: Waveform | null
  source: 'file' | 'navidrome'
}

export interface Menu {
  x: number
  y: number
  /** song time under the pointer */
  at: number
}

export interface State {
  project: Project
  past: Project[]
  future: Project[]
  selection: string[]
  range: Range | null
  /** a row for each channel, besides the one for all */
  advanced: boolean
  /** the row last used, see [activeGroup] */
  group: number
  tool: ClipKind
  color: string
  effect: EffectName
  song: Song | null
  /** px per second */
  zoom: number
  /** ms at the left edge of the timeline */
  scroll: number
  /** px the dock takes at the bottom of the timeline */
  dockRoom: number
  playing: boolean
  /** ms, refreshed a few times a second for the readouts */
  time: number
  rate: number
  macros: Macro[]
  clipboard: Clip[]
  menu: Menu | null
  dialog: 'navidrome' | 'help' | 'macro' | null
  toast: { id: number; text: string; tone: 'info' | 'error' } | null
}

const MACROS_KEY = 'pixmob.macros'
const ADVANCED_KEY = 'pixmob.advanced'
const HISTORY = 200

function loadMacros(): Macro[] {
  try {
    return JSON.parse(localStorage.getItem(MACROS_KEY) ?? '[]') as Macro[]
  } catch {
    return []
  }
}

function loadAdvanced(): boolean {
  try {
    return localStorage.getItem(ADVANCED_KEY) === '1'
  } catch {
    return false
  }
}

let state: State = {
  project: emptyProject(),
  past: [],
  future: [],
  selection: [],
  range: null,
  advanced: loadAdvanced(),
  group: 0,
  tool: 'hold',
  color: '#FC0000',
  effect: 'rainbow',
  song: null,
  zoom: 60,
  scroll: 0,
  dockRoom: 96,
  playing: false,
  time: 0,
  rate: 1,
  macros: loadMacros(),
  clipboard: [],
  menu: null,
  dialog: null,
  toast: null,
}

const listeners = new Set<() => void>()

export const getState = () => state

export function setState(patch: Partial<State> | ((s: State) => Partial<State>)) {
  const next = typeof patch === 'function' ? patch(state) : patch
  state = { ...state, ...next }
  if ('macros' in next) {
    try {
      localStorage.setItem(MACROS_KEY, JSON.stringify(state.macros))
    } catch {
      // the library lives for this visit only
    }
  }
  listeners.forEach((l) => l())
}

export function subscribe(listener: () => void) {
  listeners.add(listener)
  return () => listeners.delete(listener)
}

export const useStore = <T,>(select: (s: State) => T): T => useSyncExternalStore(subscribe, () => select(state))

/** The channel new lights go on: the row in use, 0 = all. */
export const activeGroup = (s: State) => (s.advanced && s.project.groups.includes(s.group) ? s.group : 0)

/** The rows on screen, top to bottom. */
export const shownGroups = (s: State) => (s.advanced ? [0, ...s.project.groups] : [0])

/** Shows or hides the channels' rows, and remembers the choice. */
export function setAdvanced(advanced: boolean) {
  setState({ advanced, selection: [], range: null })
  try {
    localStorage.setItem(ADVANCED_KEY, advanced ? '1' : '0')
  } catch {
    // for this visit only
  }
}

/** A change to the project that undo can take back. */
export function commit(change: (p: Project) => Project, extra: Partial<State> = {}) {
  setState((s) => ({
    project: change(s.project),
    past: [...s.past.slice(-HISTORY + 1), s.project],
    future: [],
    ...extra,
  }))
  autosave()
}

/** Keeps the history entry of a drag: the project before it, the result once it ends. */
export function commitFrom(before: Project) {
  setState((s) => (s.project === before ? {} : { past: [...s.past.slice(-HISTORY + 1), before], future: [] }))
  autosave()
}

export function undo() {
  const { past, project, future } = state
  if (!past.length) return
  setState({ project: past[past.length - 1], past: past.slice(0, -1), future: [project, ...future], selection: [] })
  autosave()
}

export function redo() {
  const { past, project, future } = state
  if (!future.length) return
  setState({ project: future[0], past: [...past, project], future: future.slice(1), selection: [] })
  autosave()
}

let toastId = 0
export function toast(text: string, tone: 'info' | 'error' = 'info') {
  const id = ++toastId
  setState({ toast: { id, text, tone } })
  setTimeout(() => {
    if (state.toast?.id === id) setState({ toast: null })
  }, tone === 'error' ? 6000 : 3500)
}

const projectKey = (key: string) => `pixmob.project.${key}`

let saveTimer = 0
function autosave() {
  const song = state.song
  if (!song) return
  clearTimeout(saveTimer)
  saveTimer = window.setTimeout(() => {
    try {
      localStorage.setItem(projectKey(song.key), JSON.stringify(state.project))
    } catch {
      // too big or blocked: the work stays in this tab
    }
  }, 400)
}

export function savedProject(key: string): Project | null {
  try {
    const raw = localStorage.getItem(projectKey(key))
    return raw ? withGroups(JSON.parse(raw) as Project) : null
  } catch {
    return null
  }
}
