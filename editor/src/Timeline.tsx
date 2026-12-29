import { type CSSProperties, type DragEvent, type MouseEvent, type PointerEvent, type WheelEvent, useEffect, useRef } from 'react'
import { addClip, addGroup, insertMacro, loadFile, nowMs, removeGroup, renumberGroup, seek } from './actions'
import { Icon } from './Icon'
import { type Clip, EFFECT_LABELS, type Lane, MAX_GROUPS, type Project, end, fadeOutOf, formatClock, formatSeconds, groupName, laneOf, place, turnColors } from './model'
import { type RGB, colorAt, css, hue, rgb } from './preview'
import { type State, activeGroup, commitFrom, getState, setState, shownGroups, subscribe, useStore } from './store'

const RULER = 30
/** The whole song in one strip under the ruler, with the part on screen outlined. */
const OVERVIEW = 18
/** The waveform band holds the floating panels, so it keeps this much when the screen is short. */
const WAVE_MIN = 210
const EDGE = 7
/** The bar along the top of a light that moves it; the rest of the light selects a passage. */
const HANDLE = 22
const SNAP_PX = 8
/** Under the channels' rows, for the button that adds one. */
const ADD_ROW = 30

interface Row {
  group: number
  top: number
  bottom: number
  /** where its lights end and its flashes begin */
  split: number
  /** where lights are drawn inside their lane */
  lightTop: number
  lightHeight: number
  flashTop: number
  flashHeight: number
  handle: number
}

interface Layout {
  waveTop: number
  lanesTop: number
  bottom: number
  rows: Row[]
}

const hasWork = (s: State) => s.song !== null || s.project.clips.length > 0

/** The lanes under the waveform: lights and flashes, in advanced mode a slimmer pair for every channel. */
function layout(height: number, s: State): Layout {
  const usable = Math.max(260, height - RULER - OVERVIEW - s.dockRoom)
  const flashes = Math.round(Math.min(112, Math.max(72, usable * 0.16)))
  const lights = Math.max(110, Math.min(Math.round(usable * 0.42), usable - flashes - WAVE_MIN))
  const waveTop = RULER + OVERVIEW
  if (!s.advanced) {
    const top = waveTop + Math.max(60, usable - flashes - lights)
    const split = top + lights
    const bottom = split + flashes
    const row = { group: 0, top, bottom, split, lightTop: top + 24, lightHeight: lights - 32, flashTop: split + 24, flashHeight: flashes - 32, handle: HANDLE }
    return { waveTop, lanesTop: top, bottom, rows: [row] }
  }
  const groups = shownGroups(s)
  const n = groups.length
  const h = Math.max(28, Math.min(180, Math.floor(Math.min(Math.max(lights + flashes - ADD_ROW, n * 96), usable - WAVE_MIN - ADD_ROW) / n)))
  const lanesTop = waveTop + Math.max(60, usable - ADD_ROW - h * n)
  const pad = h < 60 ? 3 : 8
  const flashHeight = Math.round(Math.min(36, Math.max(7, (h - pad * 3) * 0.2)))
  const lightHeight = h - pad * 3 - flashHeight
  const handle = Math.round(Math.min(HANDLE, Math.max(5, lightHeight * 0.4)))
  const rows = groups.map((group, i) => {
    const top = lanesTop + i * h
    const lightTop = top + pad
    const flashTop = lightTop + lightHeight + pad
    return { group, top, bottom: top + h, split: flashTop - pad / 2, lightTop, lightHeight, flashTop, flashHeight, handle }
  })
  return { waveTop, lanesTop, bottom: lanesTop + h * n, rows }
}

type Zone = 'start' | 'end' | 'handle' | 'body'

type Hit =
  | { area: 'ruler' | 'overview' }
  | { area: 'wave' | 'lights' | 'flashes' | 'none'; group?: number; clip?: Clip; zone?: Zone }

type Drag =
  | { kind: 'seek' }
  | { kind: 'overview' }
  | { kind: 'pan'; x: number; scroll: number }
  /** row: where it starts, null over the waveform, where it takes them all */
  | { kind: 'marquee'; from: number; x: number; row: number | null; moved: boolean; clip?: Clip; add: boolean }
  | { kind: 'move'; before: Project; primary: Clip; grab: number; row: number; starts: Map<string, number> }
  | { kind: 'resize'; before: Project; clip: Clip; edge: 'start' | 'end' }

const LIGHT = '#f5f2e7'

function stripe(c: Clip, i: number): string {
  const list = turnColors(c)
  if (list.length) return list[i % list.length]
  switch (c.effect) {
    case 'rainbow': return css(hue(i * 30))
    case 'confetti': return css(hue(((i * 7) % 12) * 30))
    case 'police': return i % 2 ? '#0000fc' : '#fc0000'
    case 'fire': return css([252, ((i * 37) % 32) * 4, 0])
    default: return c.color
  }
}

export function Timeline() {
  const canvas = useRef<HTMLCanvasElement>(null)
  const drag = useRef<Drag | null>(null)
  const frame = useRef(0)
  const lastTime = useRef(0)
  const beside = useStore((s) => s.advanced && hasWork(s))

  useEffect(() => {
    const el = canvas.current!
    const draw = () => {
      frame.current = 0
      paint(el)
    }
    const schedule = () => {
      if (!frame.current) frame.current = requestAnimationFrame(draw)
    }
    const resize = new ResizeObserver(schedule)
    resize.observe(el)
    const unsubscribe = subscribe(schedule)
    // while the song plays: redraw every frame, follow the playhead, refresh the readouts
    let loop = 0
    const tick = () => {
      const s = getState()
      if (s.playing) {
        const now = nowMs()
        const visible = (el.clientWidth / s.zoom) * 1000
        if (!drag.current && (now > s.scroll + visible * 0.92 || now < s.scroll)) setState({ scroll: Math.max(0, now - visible * 0.08) })
        if (now - lastTime.current > 100 || now < lastTime.current) {
          lastTime.current = now
          setState({ time: now })
        }
        paint(el)
      }
      loop = requestAnimationFrame(tick)
    }
    loop = requestAnimationFrame(tick)
    return () => {
      resize.disconnect()
      unsubscribe()
      cancelAnimationFrame(loop)
      cancelAnimationFrame(frame.current)
    }
  }, [])

  const local = (e: { clientX: number; clientY: number }) => {
    const r = canvas.current!.getBoundingClientRect()
    return { x: e.clientX - r.left, y: e.clientY - r.top }
  }
  const msAt = (x: number) => {
    const s = getState()
    return Math.max(0, s.scroll + (x * 1000) / s.zoom)
  }
  const xAt = (ms: number) => {
    const s = getState()
    return ((ms - s.scroll) * s.zoom) / 1000
  }

  /** The index of the row under [y], the nearest one outside them. */
  const rowAt = (y: number) => {
    const { rows } = layout(canvas.current!.clientHeight, getState())
    const i = rows.findIndex((r) => y < r.bottom)
    return i < 0 ? rows.length - 1 : i
  }

  function hit(x: number, y: number): Hit {
    if (y < RULER) return { area: 'ruler' }
    if (y < RULER + OVERVIEW) return { area: 'overview' }
    const l = layout(canvas.current!.clientHeight, getState())
    if (y < l.lanesTop) return { area: 'wave' }
    if (y >= l.bottom) return { area: 'none' }
    const r = l.rows[rowAt(y)]
    const { group } = r
    const area = y < r.split ? 'lights' : 'flashes'
    const clips = getState().project.clips.filter((c) => laneOf(c) === area && c.group === group)
    for (let i = clips.length - 1; i >= 0; i--) {
      const c = clips[i]
      const x0 = xAt(c.start)
      const x1 = Math.max(xAt(end(c)), x0 + (c.kind === 'flash' ? 8 : 4))
      if (x < x0 - (area === 'flashes' ? 3 : 0) || x > x1 + (area === 'flashes' ? 3 : 0)) continue
      if (c.kind === 'flash') return { area, group, clip: c, zone: 'handle' }
      if (x1 - x0 > EDGE * 3) {
        if (x - x0 <= EDGE) return { area, group, clip: c, zone: 'start' }
        if (x1 - x <= EDGE) return { area, group, clip: c, zone: 'end' }
      }
      return { area, group, clip: c, zone: y < r.lightTop + r.handle ? 'handle' : 'body' }
    }
    return { area, group }
  }

  /** Scrolls so the time under [x] on the overview strip sits mid-screen. */
  function centerOn(x: number) {
    const s = getState()
    const w = canvas.current!.clientWidth
    const t = ((x - OVERVIEW_PAD) / (w - OVERVIEW_PAD * 2)) * songLength()
    setState({ scroll: Math.max(0, t - ((w / 2) * 1000) / s.zoom) })
  }

  /** [ms] pulled to a beat, a clip edge or the playhead when close, unless Alt is held. */
  function snap(ms: number, skip: Set<string>, alt: boolean): number {
    if (alt) return Math.max(0, Math.round(ms))
    const s = getState()
    const reach = (SNAP_PX * 1000) / s.zoom
    let best = ms
    let distance = reach
    const consider = (t: number) => {
      const d = Math.abs(t - ms)
      if (d < distance) {
        distance = d
        best = t
      }
    }
    if (s.project.bpm > 0) {
      const beat = 60000 / s.project.bpm
      consider(s.project.beatOffset + Math.round((ms - s.project.beatOffset) / beat) * beat)
    }
    const shown = shownGroups(s)
    for (const c of s.project.clips) {
      if (skip.has(c.id) || !shown.includes(c.group)) continue
      consider(c.start)
      consider(end(c))
    }
    consider(nowMs())
    return Math.max(0, Math.round(best))
  }

  function onPointerDown(e: PointerEvent<HTMLCanvasElement>) {
    if (e.button === 2) return
    const { x, y } = local(e)
    const el = canvas.current!
    el.setPointerCapture(e.pointerId)
    const s = getState()
    if (s.menu) setState({ menu: null })
    if (e.button === 1) {
      drag.current = { kind: 'pan', x, scroll: s.scroll }
      return
    }
    const h = hit(x, y)
    if (h.area === 'ruler') {
      drag.current = { kind: 'seek' }
      seek(msAt(x))
      return
    }
    if (h.area === 'overview') {
      drag.current = { kind: 'overview' }
      centerOn(x)
      return
    }
    if ('group' in h && h.group !== undefined && h.group !== s.group) setState({ group: h.group })
    if ('clip' in h && h.clip && h.zone !== 'body') {
      const c = h.clip
      let selection = s.selection
      if (e.shiftKey || e.metaKey || e.ctrlKey) {
        selection = selection.includes(c.id) ? selection.filter((id) => id !== c.id) : [...selection, c.id]
      } else if (!selection.includes(c.id)) {
        selection = [c.id]
      }
      setState({ selection, range: null })
      if (h.zone === 'start' || h.zone === 'end') {
        drag.current = { kind: 'resize', before: s.project, clip: c, edge: h.zone }
      } else {
        const ids = new Set(selection)
        const starts = new Map(s.project.clips.filter((x) => ids.has(x.id)).map((x) => [x.id, x.start]))
        drag.current = { kind: 'move', before: s.project, primary: c, grab: msAt(x) - c.start, row: rowAt(y), starts }
      }
      return
    }
    // on empty space or the body of a light: a drag selects a passage, a click selects or seeks
    drag.current = { kind: 'marquee', from: msAt(x), x, row: h.area === 'lights' || h.area === 'flashes' ? rowAt(y) : null, moved: false, clip: 'clip' in h ? h.clip : undefined, add: e.shiftKey || e.metaKey || e.ctrlKey }
  }

  function onPointerMove(e: PointerEvent<HTMLCanvasElement>) {
    const { x, y } = local(e)
    const d = drag.current
    const el = canvas.current!
    if (!d) {
      const h = hit(x, y)
      const zone = 'zone' in h ? h.zone : undefined
      el.style.cursor = h.area === 'ruler' ? 'col-resize' : h.area === 'overview' ? 'pointer' : zone === 'start' || zone === 'end' ? 'ew-resize' : zone === 'handle' ? 'grab' : 'crosshair'
      return
    }
    const s = getState()
    if (d.kind === 'seek') {
      seek(msAt(x))
    } else if (d.kind === 'overview') {
      centerOn(x)
    } else if (d.kind === 'pan') {
      setState({ scroll: Math.max(0, d.scroll - ((x - d.x) * 1000) / s.zoom) })
    } else if (d.kind === 'marquee') {
      if (!d.moved && Math.abs(x - d.x) < 4) return
      d.moved = true
      const at = msAt(x)
      const rows = shownGroups(s)
      const to = rowAt(y)
      const groups = d.row === null ? rows : rows.slice(Math.min(d.row, to), Math.max(d.row, to) + 1)
      const range = { start: Math.min(d.from, at), end: Math.max(d.from, at), groups }
      const selection = s.project.clips.filter((c) => groups.includes(c.group) && end(c) > range.start && c.start < range.end).map((c) => c.id)
      setState({ range, selection })
    } else if (d.kind === 'move') {
      if (!d.starts.size) return
      el.style.cursor = 'grabbing'
      const target = snap(msAt(x) - d.grab, new Set(d.starts.keys()), e.altKey)
      const delta = target - (d.starts.get(d.primary.id) ?? d.primary.start)
      const minStart = Math.min(...d.starts.values())
      const shift = Math.max(delta, -minStart)
      // up and down they change channel, all by the same number of rows
      const rows = shownGroups(s)
      const at = d.before.clips.filter((c) => d.starts.has(c.id)).map((c) => rows.indexOf(c.group))
      const down = Math.min(rows.length - 1 - Math.max(...at), Math.max(-Math.min(...at), rowAt(y) - d.row))
      const onto = (group: number) => rows[rows.indexOf(group) + down] ?? group
      setState({
        group: onto(d.primary.group),
        project: {
          ...d.before,
          clips: d.before.clips.map((c) => (d.starts.has(c.id) ? { ...c, start: (d.starts.get(c.id) ?? c.start) + shift, group: onto(c.group) } : c)),
        },
      })
    } else if (d.kind === 'resize') {
      const c = d.clip
      const at = snap(msAt(x), new Set([c.id]), e.altKey)
      const next = d.edge === 'start'
        ? { start: Math.min(at, end(c) - 50), duration: end(c) - Math.min(at, end(c) - 50) }
        : { start: c.start, duration: Math.max(50, at - c.start) }
      setState({ project: { ...d.before, clips: d.before.clips.map((x) => (x.id === c.id ? { ...x, ...next } : x)) } })
    }
  }

  function onPointerUp(e: PointerEvent<HTMLCanvasElement>) {
    const d = drag.current
    drag.current = null
    if (!d) return
    const { x } = local(e)
    if (d.kind === 'marquee' && !d.moved) {
      const s = getState()
      if (d.clip) {
        const id = d.clip.id
        setState({ selection: d.add ? (s.selection.includes(id) ? s.selection.filter((x) => x !== id) : [...s.selection, id]) : [id], range: null })
      } else {
        setState({ selection: [], range: null })
        seek(msAt(x))
      }
    } else if (d.kind === 'move' || d.kind === 'resize') {
      const s = getState()
      const touched = d.kind === 'move' ? new Set(d.starts.keys()) : new Set([d.clip.id])
      const changed = s.project.clips.filter((c) => touched.has(c.id) && laneOf(c) === 'lights')
      const rest = s.project.clips.filter((c) => !touched.has(c.id) || laneOf(c) !== 'lights')
      setState({ project: { ...s.project, clips: place(rest, changed) } })
      commitFrom(d.before)
    }
  }

  function onDoubleClick(e: MouseEvent<HTMLCanvasElement>) {
    const { x, y } = local(e)
    const h = hit(x, y)
    if ('clip' in h && h.clip) {
      seek(h.clip.start)
      return
    }
    const s = getState()
    const at = snap(msAt(x), new Set(), e.altKey)
    if (h.area === 'flashes') addClip('flash', at)
    else if (h.area === 'lights') addClip(s.tool === 'flash' ? 'hold' : s.tool, at)
  }

  function onContextMenu(e: MouseEvent<HTMLCanvasElement>) {
    e.preventDefault()
    const { x, y } = local(e)
    const h = hit(x, y)
    if ('group' in h && h.group !== undefined) setState({ group: h.group })
    const s = getState()
    if ('clip' in h && h.clip && !s.selection.includes(h.clip.id)) setState({ selection: [h.clip.id], range: null })
    setState({ menu: { x: e.clientX, y: e.clientY, at: msAt(x) } })
  }

  function onWheel(e: WheelEvent<HTMLCanvasElement>) {
    const s = getState()
    const { x } = local(e)
    if (e.ctrlKey || e.metaKey) {
      const at = msAt(x)
      const zoom = Math.min(800, Math.max(4, s.zoom * Math.exp(-e.deltaY * 0.0025)))
      setState({ zoom, scroll: Math.max(0, at - (x * 1000) / zoom) })
    } else {
      const delta = Math.abs(e.deltaX) > Math.abs(e.deltaY) ? e.deltaX : e.deltaY
      setState({ scroll: Math.max(0, s.scroll + (delta * 1000) / s.zoom) })
    }
  }

  function onDrop(e: DragEvent<HTMLCanvasElement>) {
    const id = e.dataTransfer.getData('application/x-pixmob-macro')
    if (id) {
      e.preventDefault()
      const { x, y } = local(e)
      const h = hit(x, y)
      if ('group' in h && h.group !== undefined) setState({ group: h.group })
      const s = getState()
      const macro = s.macros.find((m) => m.id === id)
      if (macro) insertMacro(macro, snap(msAt(x), new Set(s.project.clips.map((c) => c.id)), e.altKey))
      return
    }
    const file = e.dataTransfer.files?.[0]
    if (file) {
      e.preventDefault()
      void loadFile(file)
    }
  }

  return (
    <>
      <canvas
        ref={canvas}
        className={beside ? 'timeline beside' : 'timeline'}
        aria-label="Timeline dello show: trascina per selezionare, doppio clic per aggiungere, tasto destro per il menu"
        onPointerDown={onPointerDown}
        onPointerMove={onPointerMove}
        onPointerUp={onPointerUp}
        onPointerCancel={() => (drag.current = null)}
        onDoubleClick={onDoubleClick}
        onContextMenu={onContextMenu}
        onWheel={onWheel}
        onDragOver={(e) => e.preventDefault()}
        onDrop={onDrop}
      />
      {beside && <Heads />}
    </>
  )
}

const NUMBERS = Array.from({ length: 31 }, (_, i) => i + 1)

/** The channels' names beside their rows, each with the light it shows at the cursor. */
function Heads() {
  const groups = useStore((s) => s.project.groups)
  const active = useStore(activeGroup)
  const list = useRef<HTMLUListElement>(null)

  useEffect(() => {
    const draw = () => {
      const s = getState()
      const clips = [...s.project.clips].sort((a, b) => a.start - b.start)
      const t = s.playing ? nowMs() : s.time
      list.current?.querySelectorAll<HTMLElement>('.led').forEach((led, i) => {
        led.style.background = css(colorAt(clips, t, [0, ...groups][i]).map(Math.round) as RGB)
      })
    }
    let frame = 0
    const loop = () => {
      if (getState().playing) draw()
      frame = requestAnimationFrame(loop)
    }
    draw()
    frame = requestAnimationFrame(loop)
    const unsubscribe = subscribe(() => {
      if (!getState().playing) draw()
    })
    return () => {
      cancelAnimationFrame(frame)
      unsubscribe()
    }
  }, [groups])

  return (
    <div className="heads" style={{ '--rows': groups.length + 1 } as CSSProperties}>
      <div className="heads-rows">
        <ul ref={list}>
          {[0, ...groups].map((g) => (
            <li key={g} className={g === active ? 'head active' : 'head'} onPointerDown={() => setState({ group: g })}>
              <button className="head-name" aria-pressed={g === active} onClick={() => setState({ group: g })} title={g ? `Le luci nuove vanno sul canale ${g}` : 'Le luci nuove vanno a tutti i canali'}>
                <i className="led" aria-hidden="true" />
                {groupName(g)}
              </button>
              {g > 0 && (
                <>
                  <label className="head-btn" title="Cambia il numero del canale">
                    <Icon name="expandMore" size={18} />
                    <select value={g} aria-label={`Numero del canale ${g}`} onChange={(e) => renumberGroup(g, Number(e.target.value))}>
                      {NUMBERS.map((n) => (
                        <option key={n} value={n} disabled={n !== g && groups.includes(n)}>{groupName(n)}</option>
                      ))}
                    </select>
                  </label>
                  <button className="head-btn" onClick={() => removeGroup(g)} aria-label={`Togli il canale ${g}`} title="Togli il canale e le sue luci">
                    <Icon name="close" size={16} />
                  </button>
                </>
              )}
            </li>
          ))}
        </ul>
        <div className="add-row">
          <button className="chip-btn" onClick={addGroup} disabled={groups.length >= MAX_GROUPS} title={groups.length >= MAX_GROUPS ? `Al massimo ${MAX_GROUPS} canali` : 'Aggiungi la riga di un canale'}>
            <Icon name="add" size={16} /> Canale
          </button>
          {!groups.length && <p>Una riga per ogni canale che usi: le sue luci coprono quelle per tutti, solo sui suoi braccialetti.</p>}
        </div>
      </div>
    </div>
  )
}

function paint(el: HTMLCanvasElement) {
  const s = getState()
  const dpr = window.devicePixelRatio || 1
  const w = el.clientWidth
  const h = el.clientHeight
  if (el.width !== Math.round(w * dpr) || el.height !== Math.round(h * dpr)) {
    el.width = Math.round(w * dpr)
    el.height = Math.round(h * dpr)
  }
  const ctx = el.getContext('2d')!
  ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
  ctx.fillStyle = '#121211'
  ctx.fillRect(0, 0, w, h)
  if (!s.song && !s.project.clips.length) return

  const l = layout(h, s)
  const height = l.rows[0].bottom - l.rows[0].top
  if (l.lanesTop !== lanesTop || height !== rowHeight) {
    lanesTop = l.lanesTop
    rowHeight = height
    el.parentElement?.style.setProperty('--lanes-top', `${lanesTop}px`)
    el.parentElement?.style.setProperty('--row-height', `${rowHeight}px`)
  }
  const x = (ms: number) => ((ms - s.scroll) * s.zoom) / 1000
  const t0 = s.scroll
  const t1 = s.scroll + (w * 1000) / s.zoom
  const now = s.playing ? nowMs() : s.time
  const length = s.project.meta.durationMs
  const active = activeGroup(s)

  // lanes, the channel in use a shade lighter
  for (const r of l.rows) {
    const used = l.rows.length > 1 && r.group === active
    ctx.fillStyle = used ? '#1c1b19' : '#171715'
    ctx.fillRect(0, r.top, w, r.split - r.top)
    ctx.fillStyle = used ? '#191816' : '#141413'
    ctx.fillRect(0, r.split, w, r.bottom - r.split)
  }
  ctx.fillStyle = '#3b3934'
  for (const y of [l.waveTop, ...l.rows.map((r) => r.top), ...(s.advanced ? [] : [l.rows[0].split]), l.bottom]) ctx.fillRect(0, y, w, 1)

  // past the end of the song
  if (length > 0 && x(length) < w) {
    ctx.fillStyle = 'rgba(0,0,0,0.35)'
    ctx.fillRect(Math.max(0, x(length)), RULER, w, l.bottom - RULER)
  }

  // beats and bars
  if (s.project.bpm > 0) {
    const beat = 60000 / s.project.bpm
    const px = (beat * s.zoom) / 1000
    if (px >= 7) {
      const first = Math.ceil((t0 - s.project.beatOffset) / beat)
      for (let i = first; s.project.beatOffset + i * beat <= t1; i++) {
        const bx = Math.round(x(s.project.beatOffset + i * beat)) + 0.5
        ctx.fillStyle = i % 4 === 0 ? 'rgba(236,234,227,0.10)' : 'rgba(236,234,227,0.045)'
        ctx.fillRect(bx, l.waveTop, 1, l.bottom - l.waveTop)
      }
    }
  }

  // ruler
  const steps = [100, 200, 500, 1000, 2000, 5000, 10000, 15000, 30000, 60000]
  const step = steps.find((st) => (st * s.zoom) / 1000 >= 72) ?? 60000
  ctx.font = '500 11px Archivo, system-ui, sans-serif'
  ctx.textBaseline = 'middle'
  for (let t = Math.floor(t0 / step) * step; t <= t1; t += step) {
    const tx = Math.round(x(t)) + 0.5
    ctx.fillStyle = '#3b3934'
    ctx.fillRect(tx, RULER - 8, 1, 8)
    ctx.fillStyle = '#8d8a81'
    const label = step < 1000 ? `${formatClock(t)},${Math.floor((t % 1000) / 100)}` : formatClock(t)
    if (tx + 4 + ctx.measureText(label).width <= w - 4) ctx.fillText(label, tx + 4, RULER / 2)
  }

  // the whole song, with the part on screen outlined
  const total = songLength()
  const ox = (ms: number) => OVERVIEW_PAD + (ms / total) * (w - OVERVIEW_PAD * 2)
  const oy = RULER + 4
  const oh = OVERVIEW - 8
  ctx.fillStyle = '#1c1b19'
  ctx.fillRect(OVERVIEW_PAD, oy, w - OVERVIEW_PAD * 2, oh)
  const strip = oh / l.rows.length
  const inset = l.rows.length > 1 ? 0 : 2
  l.rows.forEach((r, i) => {
    const top = oy + i * strip
    for (const c of s.project.clips) {
      if (c.group !== r.group) continue
      if (c.kind === 'flash') {
        ctx.fillStyle = c.color
        ctx.fillRect(ox(c.start), top, 1, strip)
      } else {
        ctx.fillStyle = c.kind === 'effect' ? stripe(c, 3) : c.color
        ctx.fillRect(ox(c.start), top + inset, Math.max(1, ox(end(c)) - ox(c.start)), strip - inset * 2)
      }
    }
  })
  ctx.strokeStyle = 'rgba(245,242,231,0.8)'
  ctx.lineWidth = 1
  ctx.strokeRect(Math.round(ox(t0)) + 0.5, oy - 1.5, Math.max(4, ox(t1) - ox(t0)), oh + 3)
  ctx.fillStyle = LIGHT
  ctx.fillRect(Math.round(ox(now)), oy - 2, 2, oh + 4)

  // waveform
  const wave = s.song?.waveform
  if (wave) {
    const mid = (l.waveTop + l.lanesTop) / 2
    const half = (l.lanesTop - l.waveTop) / 2 - 8
    const perPx = (wave.bucketsPerSecond * 1000) / s.zoom / 1000
    const playedX = x(now)
    for (let px = 0; px < w; px++) {
      const from = Math.floor((t0 / 1000) * wave.bucketsPerSecond + px * perPx)
      const to = Math.max(from + 1, Math.floor((t0 / 1000) * wave.bucketsPerSecond + (px + 1) * perPx))
      if (from >= wave.peaks.length) break
      let peak = 0
      for (let i = Math.max(0, from); i < Math.min(to, wave.peaks.length); i++) peak = Math.max(peak, wave.peaks[i])
      const bar = Math.max(1, peak * half)
      ctx.fillStyle = px < playedX ? 'rgba(236,234,227,0.62)' : 'rgba(185,182,172,0.32)'
      ctx.fillRect(px, mid - bar, 1, bar * 2)
    }
  } else if (s.song) {
    ctx.fillStyle = '#8d8a81'
    ctx.fillText('Lettura della forma d\'onda…', 16, (l.waveTop + l.lanesTop) / 2)
  }

  // lane names; channels' rows show them where they are empty
  ctx.fillStyle = '#8d8a81'
  ctx.font = '600 11px Archivo, system-ui, sans-serif'
  if (s.advanced) {
    const empty = (r: Row, lane: Lane) => !s.project.clips.some((c) => laneOf(c) === lane && (!c.group || c.group === r.group) && x(end(c)) > 6 && x(c.start) < 48)
    for (const r of l.rows) {
      if (r.lightHeight >= 20 && empty(r, 'lights')) ctx.fillText('Luci', 12, r.lightTop + r.lightHeight / 2)
      if (r.flashHeight >= 12 && empty(r, 'flashes')) ctx.fillText('Flash', 12, r.flashTop + r.flashHeight / 2)
    }
  } else {
    const [r] = l.rows
    ctx.fillText('Luci', 12, r.top + 14)
    ctx.fillText('Flash', 12, r.split + 14)
    const hidden = new Set(s.project.clips.filter((c) => c.group > 0).map((c) => c.group)).size
    if (hidden) ctx.fillText(hidden === 1 ? '1 canale ha luci sue: le vedi in Avanzata' : `${hidden} canali hanno luci loro: le vedi in Avanzata`, 52, r.top + 14)
  }

  // dragged range, on the rows it crosses
  if (s.range) {
    const { groups } = s.range
    const rx = x(s.range.start)
    const rw = x(s.range.end) - rx
    for (const [top, bottom] of [[RULER, l.lanesTop], ...l.rows.filter((r) => groups.includes(r.group)).map((r) => [r.top, r.bottom])]) {
      ctx.fillStyle = 'rgba(245,242,231,0.08)'
      ctx.fillRect(rx, top, rw, bottom - top)
      ctx.fillStyle = 'rgba(245,242,231,0.6)'
      ctx.fillRect(Math.round(rx), top, 1, bottom - top)
      ctx.fillRect(Math.round(rx + rw), top, 1, bottom - top)
    }
  }

  const selected = new Set(s.selection)
  const round = (cx: number, cy: number, cw: number, ch: number, radius: number) => {
    ctx.beginPath()
    ctx.roundRect(cx, cy, cw, ch, Math.min(radius, cw / 2))
  }

  /** [faint]: a light for all, seen on a channel's row. */
  const drawLight = (c: Clip, r: Row, faint: boolean) => {
    const lt = r.lightTop
    const lh = r.lightHeight
    const cx = x(c.start)
    const cw = Math.max(2, x(end(c)) - cx)
    const radius = Math.min(6, lh / 3)
    ctx.save()
    round(cx, lt, cw, lh, radius)
    ctx.clip()
    if (c.kind === 'hold') {
      ctx.fillStyle = c.color
      ctx.fillRect(cx, lt, cw, lh)
      if (c.fade > 0) {
        const fw = (c.fade * s.zoom) / 1000
        const g = ctx.createLinearGradient(cx, 0, cx + fw, 0)
        g.addColorStop(0, 'rgba(23,23,21,0.95)')
        g.addColorStop(1, 'rgba(23,23,21,0)')
        ctx.fillStyle = g
        ctx.fillRect(cx, lt, fw, lh)
      }
      const out = fadeOutOf(c)
      if (out > 0) {
        const fw = (out * s.zoom) / 1000
        const g = ctx.createLinearGradient(cx + cw - fw, 0, cx + cw, 0)
        g.addColorStop(0, 'rgba(23,23,21,0)')
        g.addColorStop(1, 'rgba(23,23,21,0.95)')
        ctx.fillStyle = g
        ctx.fillRect(cx + cw - fw, lt, fw, lh)
      }
    } else {
      ctx.fillStyle = '#262522'
      ctx.fillRect(cx, lt, cw, lh)
      let i = Math.floor(Math.max(0, -cx) / 6)
      for (let sx = cx + i * 6; sx < cx + cw; sx += 6, i++) {
        ctx.fillStyle = stripe(c, i)
        ctx.fillRect(sx, lt, 3, lh)
      }
    }
    if (!faint) {
      // the handle bar: the clip's own color, darkened, carrying its name
      const [hr, hg, hb] = rgb(c.color).map((v) => Math.round(v * 0.42))
      ctx.fillStyle = c.kind === 'effect' ? 'rgba(18,18,17,0.88)' : `rgb(${hr},${hg},${hb})`
      ctx.fillRect(cx, lt, cw, r.handle)
      if (cw > 52 && r.handle >= 13) {
        ctx.font = `600 ${r.handle < 18 ? 11 : 12}px Archivo, system-ui, sans-serif`
        ctx.fillStyle = '#f5f2e7'
        ctx.fillText(c.kind === 'effect' ? `${EFFECT_LABELS[c.effect]}  ${formatSeconds(c.duration)}` : formatSeconds(c.duration), cx + 8, lt + r.handle / 2 + 1)
      }
    }
    ctx.restore()
    if (faint) return
    if (c.kind === 'hold' && Math.max(...rgb(c.color)) < 40) {
      // a dark light would vanish into the lane
      ctx.strokeStyle = '#706d64'
      ctx.lineWidth = 1
      round(cx + 0.5, lt + 0.5, cw - 1, lh - 1, radius)
      ctx.stroke()
    }
    if (selected.has(c.id)) {
      const grip = Math.min(24, lh - 4)
      ctx.strokeStyle = LIGHT
      ctx.lineWidth = 2
      round(cx - 1, lt - 1, cw + 2, lh + 2, radius + 1)
      ctx.stroke()
      ctx.fillStyle = LIGHT
      ctx.fillRect(cx - 1, lt + (lh - grip) / 2, 4, grip)
      ctx.fillRect(cx + cw - 3, lt + (lh - grip) / 2, 4, grip)
    }
  }

  const drawFlash = (c: Clip, r: Row, faint: boolean) => {
    const cx = x(c.start)
    const cw = Math.max(8, x(end(c)) - cx)
    ctx.fillStyle = c.color
    round(cx, r.flashTop, cw, r.flashHeight, 4)
    ctx.fill()
    if (!faint && selected.has(c.id)) {
      ctx.strokeStyle = LIGHT
      ctx.lineWidth = 2
      round(cx - 2, r.flashTop - 2, cw + 4, r.flashHeight + 4, 6)
      ctx.stroke()
    }
  }

  const seen = s.project.clips.filter((c) => end(c) >= t0 && c.start <= t1)
  const draw = (c: Clip, r: Row, faint = false) => (c.kind === 'flash' ? drawFlash(c, r, faint) : drawLight(c, r, faint))
  for (const r of l.rows) {
    if (r.group) {
      ctx.globalAlpha = 0.16
      for (const c of seen) if (!c.group) draw(c, r, true)
      ctx.globalAlpha = 1
    }
    for (const c of seen) if (c.group === r.group) draw(c, r)
  }

  // a light held on the keyboard while the song plays
  const live = liveLight
  if (live) {
    const r = l.rows.find((row) => row.group === active) ?? l.rows[0]
    const cx = x(live.start)
    ctx.fillStyle = live.color
    round(cx, r.lightTop, Math.max(2, x(now) - cx), r.lightHeight, 6)
    ctx.fill()
  }

  // playhead
  const px = Math.round(x(now))
  if (px >= -2 && px <= w + 2) {
    ctx.fillStyle = LIGHT
    ctx.fillRect(px - 1, RULER - 2, 2, l.bottom - RULER + 2)
    ctx.beginPath()
    ctx.moveTo(px - 6, 4)
    ctx.lineTo(px + 6, 4)
    ctx.lineTo(px, 14)
    ctx.closePath()
    ctx.fill()
  }
}

const OVERVIEW_PAD = 12

/** Where the lanes begin, shared with the floating panels so they keep off them. */
let lanesTop = -1
/** How tall a row is, for the names beside them. */
let rowHeight = -1

/** The length the overview strip spans: the song, or the show when it runs past it. */
function songLength() {
  const s = getState()
  return Math.max(1, s.project.meta.durationMs, ...s.project.clips.map(end))
}

/** Set while a number key holds a light during playback. */
export let liveLight: { start: number; color: string } | null = null

export function setLiveLight(value: typeof liveLight) {
  liveLight = value
  setState({})
}
