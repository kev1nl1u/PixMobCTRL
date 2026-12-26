import { type DragEvent, type MouseEvent, type PointerEvent, type WheelEvent, useEffect, useRef } from 'react'
import { addClip, insertMacro, loadFile, nowMs, seek } from './actions'
import { type Clip, EFFECT_LABELS, type Project, confettiColors, end, fadeOutOf, formatClock, formatSeconds, laneOf, place } from './model'
import { hue, rgb } from './preview'
import { commitFrom, getState, setState, subscribe } from './store'

const RULER = 30
/** The whole song in one strip under the ruler, with the part on screen outlined. */
const OVERVIEW = 18
/** The waveform band holds the floating panels, so it keeps this much when the screen is short. */
const WAVE_MIN = 210
/** Room left under the lanes for the floating dock. */
const DOCK_ROOM = 96
const EDGE = 7
/** The bar along the top of a light that moves it; the rest of the light selects a passage. */
const HANDLE = 22
const SNAP_PX = 8

interface Rows {
  waveTop: number
  lightsTop: number
  flashesTop: number
  bottom: number
  /** where lights are drawn inside their lane */
  lightTop: number
  lightHeight: number
  flashTop: number
  flashHeight: number
}

function rows(height: number): Rows {
  const usable = Math.max(260, height - RULER - OVERVIEW - DOCK_ROOM)
  const flashes = Math.round(Math.min(112, Math.max(72, usable * 0.16)))
  const lights = Math.max(110, Math.min(Math.round(usable * 0.42), usable - flashes - WAVE_MIN))
  const wave = Math.max(60, usable - flashes - lights)
  const waveTop = RULER + OVERVIEW
  const lightsTop = waveTop + wave
  const flashesTop = lightsTop + lights
  return {
    waveTop,
    lightsTop,
    flashesTop,
    bottom: flashesTop + flashes,
    lightTop: lightsTop + 24,
    lightHeight: lights - 32,
    flashTop: flashesTop + 24,
    flashHeight: flashes - 32,
  }
}

type Zone = 'start' | 'end' | 'handle' | 'body'

type Hit =
  | { area: 'ruler' | 'overview' }
  | { area: 'wave' | 'lights' | 'flashes' | 'none'; clip?: Clip; zone?: Zone }

type Drag =
  | { kind: 'seek' }
  | { kind: 'overview' }
  | { kind: 'pan'; x: number; scroll: number }
  | { kind: 'marquee'; from: number; x: number; moved: boolean; clip?: Clip; add: boolean }
  | { kind: 'move'; before: Project; primary: Clip; grab: number; starts: Map<string, number> }
  | { kind: 'resize'; before: Project; clip: Clip; edge: 'start' | 'end' }

const LIGHT = '#f5f2e7'

function stripe(c: Clip, i: number): string {
  const css = ([r, g, b]: number[]) => `rgb(${r},${g},${b})`
  switch (c.effect) {
    case 'rainbow': return css(hue(i * 30))
    case 'confetti': {
      const list = confettiColors(c)
      return list.length ? list[i % list.length] : css(hue(((i * 7) % 12) * 30))
    }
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

  function hit(x: number, y: number): Hit {
    const r = rows(canvas.current!.clientHeight)
    if (y < RULER) return { area: 'ruler' }
    if (y < RULER + OVERVIEW) return { area: 'overview' }
    const area = y < r.lightsTop ? 'wave' : y < r.flashesTop ? 'lights' : y < r.bottom ? 'flashes' : 'none'
    if (area !== 'lights' && area !== 'flashes') return { area }
    const clips = getState().project.clips.filter((c) => laneOf(c) === area)
    for (let i = clips.length - 1; i >= 0; i--) {
      const c = clips[i]
      const x0 = xAt(c.start)
      const x1 = Math.max(xAt(end(c)), x0 + (c.kind === 'flash' ? 8 : 4))
      if (x < x0 - (area === 'flashes' ? 3 : 0) || x > x1 + (area === 'flashes' ? 3 : 0)) continue
      if (c.kind === 'flash') return { area, clip: c, zone: 'handle' }
      if (x1 - x0 > EDGE * 3) {
        if (x - x0 <= EDGE) return { area, clip: c, zone: 'start' }
        if (x1 - x <= EDGE) return { area, clip: c, zone: 'end' }
      }
      return { area, clip: c, zone: y < r.lightTop + HANDLE ? 'handle' : 'body' }
    }
    return { area }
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
    for (const c of s.project.clips) {
      if (skip.has(c.id)) continue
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
        drag.current = { kind: 'move', before: s.project, primary: c, grab: msAt(x) - c.start, starts }
      }
      return
    }
    // on empty space or the body of a light: a drag selects a passage, a click selects or seeks
    drag.current = { kind: 'marquee', from: msAt(x), x, moved: false, clip: 'clip' in h ? h.clip : undefined, add: e.shiftKey || e.metaKey || e.ctrlKey }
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
      const range = { start: Math.min(d.from, at), end: Math.max(d.from, at) }
      const selection = s.project.clips.filter((c) => end(c) > range.start && c.start < range.end).map((c) => c.id)
      setState({ range, selection })
    } else if (d.kind === 'move') {
      el.style.cursor = 'grabbing'
      const target = snap(msAt(x) - d.grab, new Set(d.starts.keys()), e.altKey)
      const delta = target - (d.starts.get(d.primary.id) ?? d.primary.start)
      const minStart = Math.min(...d.starts.values())
      const shift = Math.max(delta, -minStart)
      setState({
        project: { ...d.before, clips: d.before.clips.map((c) => (d.starts.has(c.id) ? { ...c, start: (d.starts.get(c.id) ?? c.start) + shift } : c)) },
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
      const macro = getState().macros.find((m) => m.id === id)
      const s = getState()
      if (macro) insertMacro(macro, snap(msAt(local(e).x), new Set(s.project.clips.map((c) => c.id)), e.altKey))
      return
    }
    const file = e.dataTransfer.files?.[0]
    if (file) {
      e.preventDefault()
      void loadFile(file)
    }
  }

  return (
    <canvas
      ref={canvas}
      className="timeline"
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

  const r = rows(h)
  if (r.lightsTop !== lanesTop) {
    lanesTop = r.lightsTop
    el.parentElement?.style.setProperty('--lanes-top', `${lanesTop}px`)
  }
  const x = (ms: number) => ((ms - s.scroll) * s.zoom) / 1000
  const t0 = s.scroll
  const t1 = s.scroll + (w * 1000) / s.zoom
  const now = s.playing ? nowMs() : s.time
  const length = s.project.meta.durationMs

  // lanes
  ctx.fillStyle = '#171715'
  ctx.fillRect(0, r.lightsTop, w, r.flashesTop - r.lightsTop)
  ctx.fillStyle = '#141413'
  ctx.fillRect(0, r.flashesTop, w, r.bottom - r.flashesTop)
  ctx.fillStyle = '#3b3934'
  for (const y of [r.waveTop, r.lightsTop, r.flashesTop, r.bottom]) ctx.fillRect(0, y, w, 1)

  // past the end of the song
  if (length > 0 && x(length) < w) {
    ctx.fillStyle = 'rgba(0,0,0,0.35)'
    ctx.fillRect(Math.max(0, x(length)), RULER, w, r.bottom - RULER)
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
        ctx.fillRect(bx, r.waveTop, 1, r.bottom - r.waveTop)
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
  for (const c of s.project.clips) {
    if (c.kind === 'flash') {
      ctx.fillStyle = c.color
      ctx.fillRect(ox(c.start), oy, 1, oh)
    } else {
      ctx.fillStyle = c.kind === 'effect' ? stripe(c, 3) : c.color
      ctx.fillRect(ox(c.start), oy + 2, Math.max(1, ox(end(c)) - ox(c.start)), oh - 4)
    }
  }
  ctx.strokeStyle = 'rgba(245,242,231,0.8)'
  ctx.lineWidth = 1
  ctx.strokeRect(Math.round(ox(t0)) + 0.5, oy - 1.5, Math.max(4, ox(t1) - ox(t0)), oh + 3)
  ctx.fillStyle = LIGHT
  ctx.fillRect(Math.round(ox(now)), oy - 2, 2, oh + 4)

  // waveform
  const wave = s.song?.waveform
  if (wave) {
    const mid = (r.waveTop + r.lightsTop) / 2
    const half = (r.lightsTop - r.waveTop) / 2 - 8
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
    ctx.fillText('Lettura della forma d\'onda…', 16, (r.waveTop + r.lightsTop) / 2)
  }

  // lane names
  ctx.fillStyle = '#8d8a81'
  ctx.font = '600 11px Archivo, system-ui, sans-serif'
  ctx.fillText('Luci', 12, r.lightsTop + 14)
  ctx.fillText('Flash', 12, r.flashesTop + 14)

  // dragged range
  if (s.range) {
    const rx = x(s.range.start)
    const rw = x(s.range.end) - rx
    ctx.fillStyle = 'rgba(245,242,231,0.08)'
    ctx.fillRect(rx, RULER, rw, r.bottom - RULER)
    ctx.fillStyle = 'rgba(245,242,231,0.6)'
    ctx.fillRect(Math.round(rx), RULER, 1, r.bottom - RULER)
    ctx.fillRect(Math.round(rx + rw), RULER, 1, r.bottom - RULER)
  }

  const selected = new Set(s.selection)
  const round = (cx: number, cy: number, cw: number, ch: number, radius: number) => {
    ctx.beginPath()
    ctx.roundRect(cx, cy, cw, ch, Math.min(radius, cw / 2))
  }

  // lights
  const lt = r.lightTop
  const lh = r.lightHeight
  for (const c of s.project.clips) {
    if (laneOf(c) !== 'lights' || end(c) < t0 || c.start > t1) continue
    const cx = x(c.start)
    const cw = Math.max(2, x(end(c)) - cx)
    ctx.save()
    round(cx, lt, cw, lh, 6)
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
    // the handle bar: the clip's own color, darkened, carrying its name
    const [hr, hg, hb] = rgb(c.color).map((v) => Math.round(v * 0.42))
    ctx.fillStyle = c.kind === 'effect' ? 'rgba(18,18,17,0.88)' : `rgb(${hr},${hg},${hb})`
    ctx.fillRect(cx, lt, cw, HANDLE)
    if (cw > 52) {
      ctx.font = '600 12px Archivo, system-ui, sans-serif'
      ctx.fillStyle = '#f5f2e7'
      ctx.fillText(c.kind === 'effect' ? `${EFFECT_LABELS[c.effect]}  ${formatSeconds(c.duration)}` : formatSeconds(c.duration), cx + 8, lt + HANDLE / 2 + 1)
    }
    ctx.restore()
    if (selected.has(c.id)) {
      ctx.strokeStyle = LIGHT
      ctx.lineWidth = 2
      round(cx - 1, lt - 1, cw + 2, lh + 2, 7)
      ctx.stroke()
      ctx.fillStyle = LIGHT
      ctx.fillRect(cx - 1, lt + lh / 2 - 12, 4, 24)
      ctx.fillRect(cx + cw - 3, lt + lh / 2 - 12, 4, 24)
    }
  }

  // flashes
  const ft = r.flashTop
  const fh = r.flashHeight
  for (const c of s.project.clips) {
    if (c.kind !== 'flash' || end(c) < t0 || c.start > t1) continue
    const cx = x(c.start)
    const cw = Math.max(8, x(end(c)) - cx)
    ctx.fillStyle = c.color
    round(cx, ft, cw, fh, 4)
    ctx.fill()
    if (selected.has(c.id)) {
      ctx.strokeStyle = LIGHT
      ctx.lineWidth = 2
      round(cx - 2, ft - 2, cw + 4, fh + 4, 6)
      ctx.stroke()
    }
  }

  // a light held on the keyboard while the song plays
  const live = liveLight
  if (live) {
    const cx = x(live.start)
    ctx.fillStyle = live.color
    round(cx, lt, Math.max(2, x(now) - cx), lh, 6)
    ctx.fill()
  }

  // playhead
  const px = Math.round(x(now))
  if (px >= -2 && px <= w + 2) {
    ctx.fillStyle = LIGHT
    ctx.fillRect(px - 1, RULER - 2, 2, r.bottom - RULER + 2)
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
