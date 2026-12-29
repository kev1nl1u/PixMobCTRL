// What the buttons, menus and keys do.
import { type NavidromeLogin, type NavidromeSong, decodeWaveform, readTags, streamUrl } from './audio'
import {
  type Clip,
  type ClipKind,
  type Macro,
  type Project,
  MAX_GROUPS,
  cut,
  emptyProject,
  end,
  fileName,
  freeGroup,
  fromShow,
  laneOf,
  makeClip,
  newId,
  oneColor,
  place,
  snapColor,
  stamp,
  toShow,
  withGroups,
} from './model'
import { activeGroup, commit, getState, savedProject, setState, shownGroups, toast } from './store'

export const audio = new Audio()
audio.preload = 'auto'

audio.addEventListener('play', () => setState({ playing: true }))
audio.addEventListener('pause', () => setState({ playing: false, time: nowMs() }))
audio.addEventListener('ended', () => setState({ playing: false }))
audio.addEventListener('loadedmetadata', () => {
  const ms = audio.duration * 1000
  if (Number.isFinite(ms) && ms > 0 && getState().project.meta.durationMs !== Math.round(ms)) {
    setState((s) => ({ project: { ...s.project, meta: { ...s.project.meta, durationMs: Math.round(ms) } } }))
  }
})
audio.addEventListener('error', () => {
  if (audio.src) toast('Questa canzone non si riesce a riprodurre nel browser', 'error')
})

export const nowMs = () => audio.currentTime * 1000

export function togglePlay() {
  if (!getState().song) return
  if (audio.paused) void audio.play().catch(() => toast('Il browser ha bloccato la riproduzione: premi di nuovo Play', 'error'))
  else audio.pause()
}

export function seek(ms: number) {
  const s = getState()
  const last = Math.max(0, ...s.project.clips.map((c) => c.start + c.duration))
  const max = s.project.meta.durationMs || audio.duration * 1000 || last
  const to = Math.max(0, Math.min(ms, max))
  // without a song the cursor still moves, to preview a show opened on its own
  if (s.song) audio.currentTime = to / 1000
  setState({ time: s.song ? nowMs() : to })
}

export function setRate(rate: number) {
  audio.playbackRate = rate
  setState({ rate })
}

function openSong(url: string, key: string, source: 'file' | 'navidrome', meta: Project['meta'], data: Promise<ArrayBuffer>) {
  const previous = getState().song
  if (previous?.source === 'file') URL.revokeObjectURL(previous.url)
  audio.pause()
  audio.src = url
  audio.playbackRate = getState().rate
  const saved = savedProject(key)
  const current = getState()
  // a show opened before its song keeps its lights, under the song's own title and artist
  const kept = !current.song && current.project.clips.length ? { ...current.project, meta: { ...current.project.meta, ...meta } } : null
  const project = saved ?? kept ?? { ...emptyProject(), meta }
  setState({
    song: { url, key, source, waveform: null },
    project,
    past: [],
    future: [],
    selection: [],
    range: null,
    group: 0,
    advanced: current.advanced || project.groups.length > 0,
    scroll: 0,
    time: 0,
  })
  if (saved) toast(`Ripreso il lavoro su ${meta.title || 'questa canzone'}`)
  data
    .then(decodeWaveform)
    .then((waveform) => {
      if (getState().song?.key !== key) return
      setState((s) => ({
        song: s.song && { ...s.song, waveform },
        project: s.project.meta.durationMs ? s.project : { ...s.project, meta: { ...s.project.meta, durationMs: Math.round(waveform.durationMs) } },
      }))
    })
    .catch(() => toast('Forma d\'onda non disponibile per questa canzone', 'error'))
}

export async function loadFile(file: File) {
  if (!file.type.startsWith('audio/') && !/\.(mp3|flac|m4a|aac|ogg|opus|wav)$/i.test(file.name)) {
    if (file.name.endsWith('.json')) return importShowFile(file)
    toast(`${file.name} non è un file audio`, 'error')
    return
  }
  const tags = await readTags(file)
  openSong(URL.createObjectURL(file), `file:${file.name}:${file.size}`, 'file', { ...tags, durationMs: 0 }, file.arrayBuffer())
}

export function loadNavidrome(login: NavidromeLogin, song: NavidromeSong) {
  const url = streamUrl(login, song.id)
  const data = fetch(url).then((r) => {
    if (!r.ok) throw new Error(String(r.status))
    return r.arrayBuffer()
  })
  openSong(url, `navidrome:${song.id}`, 'navidrome', { title: song.title, artist: song.artist, album: song.album, durationMs: song.durationMs }, data)
  setState({ dialog: null })
}

export async function importShowFile(file: File) {
  try {
    importShowText(await file.text())
  } catch (e) {
    toast(`Importazione non riuscita: ${(e as Error).message}`, 'error')
  }
}

/** One of the app's own shows, shipped with the editor. */
export async function openExample(path: string) {
  try {
    const response = await fetch(path)
    if (!response.ok) throw new Error(String(response.status))
    importShowText(await response.text())
  } catch (e) {
    toast(`Show non disponibile: ${(e as Error).message}`, 'error')
  }
}

function importShowText(text: string) {
  const { project, skipped } = fromShow(text)
  const current = getState().project
  commit(() => ({
    ...project,
    meta: {
      ...project.meta,
      title: project.meta.title || current.meta.title,
      artist: project.meta.artist || current.meta.artist,
      durationMs: getState().song ? current.meta.durationMs || project.meta.durationMs : project.meta.durationMs,
    },
  }), { selection: [], range: null, group: 0, advanced: getState().advanced || project.groups.length > 0 })
  toast(skipped ? `Show importato, ${skipped} comandi speciali tralasciati` : 'Show importato')
}

export function showJson(): string | null {
  const p = getState().project
  if (!p.meta.title.trim() || !p.meta.artist.trim()) {
    toast('Scrivi titolo e artista come li mostra l\'app musicale: PixMobCTRL li usa per trovare lo show', 'error')
    document.getElementById('song-title')?.focus()
    return null
  }
  if (!p.clips.length) {
    toast('Lo show è vuoto: aggiungi almeno una luce', 'error')
    return null
  }
  return JSON.stringify(toShow(p), null, 2) + '\n'
}

export function exportShow() {
  const json = showJson()
  if (!json) return
  const link = document.createElement('a')
  link.href = URL.createObjectURL(new Blob([json], { type: 'application/json' }))
  link.download = fileName(getState().project.meta)
  link.click()
  setTimeout(() => URL.revokeObjectURL(link.href), 1000)
  toast(`Esportato ${link.download}: aprilo nell'app da Impostazioni, Importa uno show`)
}

export async function copyShow() {
  const json = showJson()
  if (!json) return
  try {
    await navigator.clipboard.writeText(json)
    toast('JSON copiato')
  } catch {
    toast('Il browser non ha permesso la copia', 'error')
  }
}

export function setMeta(patch: Partial<Project['meta']>) {
  setState((s) => ({ project: { ...s.project, meta: { ...s.project.meta, ...patch } } }))
}

export function setBpm(bpm: number, beatOffset = getState().project.beatOffset) {
  commit((p) => ({ ...p, bpm: Math.min(300, Math.max(20, Math.round(bpm))), beatOffset }))
}

/** A new clip of [kind] at [at], in the current color, laid over what was there. */
export function addClip(kind: ClipKind, at: number, opts: Partial<Clip> = {}) {
  const s = getState()
  const length = opts.duration ?? Math.round((60000 / s.project.bpm) * 4)
  const clip = makeClip(kind, at, opts.color ?? s.color, { effect: s.effect, bpm: s.project.bpm, duration: length, group: activeGroup(s), ...opts })
  commit((p) => ({ ...p, clips: place(p.clips, [clip]) }), { selection: [clip.id], range: null })
  return clip
}

const selected = () => {
  const s = getState()
  const ids = new Set(s.selection)
  return s.project.clips.filter((c) => ids.has(c.id))
}

export function deleteSelection() {
  const ids = new Set(getState().selection)
  if (!ids.size) return
  commit((p) => ({ ...p, clips: p.clips.filter((c) => !ids.has(c.id)) }), { selection: [] })
}

/** The span to copy or save: the dragged range, else the selected clips. */
function passage(): { start: number; stop: number; clips: Clip[] } | null {
  const s = getState()
  const { range } = s
  if (range && range.end - range.start > 10) {
    const rows = s.project.clips.filter((c) => range.groups.includes(c.group))
    return { start: range.start, stop: range.end, clips: cut(rows, range.start, range.end) }
  }
  const clips = selected()
  if (!clips.length) return null
  const start = Math.min(...clips.map((c) => c.start))
  const stop = Math.max(...clips.map(end))
  return { start, stop, clips: clips.map((c) => ({ ...c, id: newId(), start: c.start - start })) }
}

export function copySelection() {
  const p = passage()
  if (!p) return false
  setState({ clipboard: p.clips })
  return true
}

export function cutSelection() {
  const s = getState()
  if (!copySelection()) return
  if (s.range) {
    const { start, end: stop, groups } = s.range
    commit((p) => ({ ...p, clips: removeSpan(p.clips, start, stop, groups) }), { selection: [] })
  } else {
    deleteSelection()
  }
}

/** What remains of [clips] once [start, stop] is cleared on the rows [groups]. */
function removeSpan(clips: Clip[], start: number, stop: number, groups: number[]): Clip[] {
  const gaps = groups.map((group) => makeClip('hold', start, '#000000', { duration: stop - start, group }))
  const ids = new Set(gaps.map((c) => c.id))
  return place(clips, gaps).filter((c) => !ids.has(c.id) && !(c.kind === 'flash' && groups.includes(c.group) && c.start >= start && c.start < stop))
}

/** [clips] at [at]: the ones of a single channel go on the row in use, mixed ones keep theirs. */
function onRow(clips: Clip[], at: number): Clip[] {
  const one = new Set(clips.map((c) => c.group ?? 0)).size === 1
  const group = activeGroup(getState())
  return stamp(clips, Math.round(at)).map((c) => ({ ...c, group: one ? group : c.group ?? 0 }))
}

/** Lays [placed] down and selects it, with a row for each of its channels. */
function lay(placed: Clip[]) {
  commit((p) => withGroups({ ...p, clips: place(p.clips, placed) }), {
    selection: placed.map((c) => c.id),
    range: null,
    advanced: getState().advanced || placed.some((c) => c.group > 0),
  })
}

export function paste(at: number) {
  const { clipboard } = getState()
  if (clipboard.length) lay(onRow(clipboard, at))
}

export function duplicateSelection() {
  const p = passage()
  if (p) lay(stamp(p.clips, p.stop))
}

export function recolorSelection(color: string) {
  const ids = getState().selection
  if (ids.length) updateClips(ids, { color })
}

export function updateClips(ids: string[], patch: Partial<Clip>) {
  const set = new Set(ids)
  commit((p) => {
    let clips = p.clips.map((c) => {
      if (!set.has(c.id)) return c
      const next = { ...c, ...patch, ...(patch.color ? { color: snapColor(patch.color) } : {}) }
      if (next.kind === 'flash') next.duration = next.attack + next.sustain + next.release
      // one color replaces the list of an effect that shows its color
      if (patch.color && !patch.colors && next.kind === 'effect' && oneColor(next.effect)) next.colors = []
      return next
    })
    // a light that grew or moved still overwrites its neighbours
    const changed = clips.filter((c) => set.has(c.id) && laneOf(c) === 'lights')
    if (changed.length) clips = place(clips.filter((c) => !set.has(c.id) || laneOf(c) !== 'lights'), changed)
    return { ...p, clips }
  })
}

export function saveMacro(name: string) {
  const p = passage()
  if (!p) {
    toast('Seleziona prima un pezzo di sequenza trascinando sulla timeline', 'error')
    return
  }
  const macro: Macro = { id: newId(), name: name.trim() || `Macro ${getState().macros.length + 1}`, length: p.stop - p.start, clips: p.clips }
  setState((s) => ({ macros: [...s.macros, macro], dialog: null }))
  toast(`Macro "${macro.name}" salvata`)
}

/** An independent copy of [macro] at [at]. */
export function insertMacro(macro: Macro, at: number) {
  lay(onRow(macro.clips, at))
}

export function deleteMacro(id: string) {
  setState((s) => ({ macros: s.macros.filter((m) => m.id !== id) }))
}

export function renameMacro(id: string, name: string) {
  if (!name.trim()) return
  setState((s) => ({ macros: s.macros.map((m) => (m.id === id ? { ...m, name: name.trim() } : m)) }))
}

export function selectAll() {
  setState((s) => ({ selection: s.project.clips.filter((c) => shownGroups(s).includes(c.group)).map((c) => c.id), range: null }))
}

/** A row for the first channel without one. */
export function addGroup() {
  const { groups } = getState().project
  const group = freeGroup(groups)
  if (group === undefined || groups.length >= MAX_GROUPS) return
  commit((p) => ({ ...p, groups: [...p.groups, group].sort((a, b) => a - b) }), { group, selection: [], range: null })
}

/** Takes the row of [group] away, with its lights and flashes. */
export function removeGroup(group: number) {
  const lost = getState().project.clips.some((c) => c.group === group)
  commit((p) => ({ ...p, groups: p.groups.filter((g) => g !== group), clips: p.clips.filter((c) => c.group !== group) }), { group: 0, selection: [], range: null })
  if (lost) toast(`Canale ${group} tolto con le sue luci: Ctrl Z lo riporta`)
}

/** Moves the row of channel [from], with all it holds, to channel [to]. */
export function renumberGroup(from: number, to: number) {
  if (getState().project.groups.includes(to)) return
  commit((p) => ({
    ...p,
    groups: p.groups.map((g) => (g === from ? to : g)).sort((a, b) => a - b),
    clips: p.clips.map((c) => (c.group === from ? { ...c, group: to } : c)),
  }), { group: to, range: null })
}

export function clearSelection() {
  setState({ selection: [], range: null, menu: null })
}
