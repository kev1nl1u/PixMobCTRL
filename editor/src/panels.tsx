import { type KeyboardEvent, useEffect, useLayoutEffect, useRef, useState } from 'react'
import {
  addClip,
  copySelection,
  cutSelection,
  deleteMacro,
  deleteSelection,
  duplicateSelection,
  insertMacro,
  nowMs,
  paste,
  recolorSelection,
  renameMacro,
  seek,
  setBpm,
  setRate,
  togglePlay,
  updateClips,
} from './actions'
import { Icon } from './Icon'
import {
  CHANCES,
  type Clip,
  type ClipKind,
  EFFECT_LABELS,
  EFFECTS,
  type EffectName,
  MAX_COLORS,
  PRESETS,
  TIMES,
  fadeOutOf,
  formatClock,
  formatSeconds,
  formatTime,
  groupName,
  laneOf,
  oneColor,
  parseAt,
  shownColors,
  snapColor,
} from './model'
import { type RGB, colorAt, hue } from './preview'
import { activeGroup, getState, setState, subscribe, useStore } from './store'

/* ---------- the wristband preview ---------- */

const LED_X = [0.24, 0.413, 0.587, 0.76]

let grain: HTMLCanvasElement | null = null
function grainTile() {
  if (grain) return grain
  grain = document.createElement('canvas')
  grain.width = grain.height = 96
  const g = grain.getContext('2d')!
  const img = g.createImageData(96, 96)
  for (let i = 0; i < img.data.length; i += 4) {
    const v = Math.random() * 255
    img.data[i] = img.data[i + 1] = img.data[i + 2] = v
    img.data[i + 3] = Math.random() * 255
  }
  g.putImageData(img, 0, 0)
  return grain
}

function drawShell(el: HTMLCanvasElement, color: RGB) {
  const dpr = window.devicePixelRatio || 1
  const w = el.clientWidth
  const h = el.clientHeight
  if (el.width !== Math.round(w * dpr)) {
    el.width = Math.round(w * dpr)
    el.height = Math.round(h * dpr)
  }
  const ctx = el.getContext('2d')!
  ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
  const [r, g, b] = color.map(Math.round)
  ctx.fillStyle = `rgb(${r},${g},${b})`
  ctx.fillRect(0, 0, w, h)
  const level = Math.max(r, g, b) / 255
  if (level > 0.02) {
    const hot = [r, g, b].map((v) => Math.round(v + (255 - v) * 0.72))
    for (const lx of LED_X) {
      const gx = w * lx
      const gy = h * 0.5
      const radius = w * 0.15
      const grad = ctx.createRadialGradient(gx, gy, 0, gx, gy, radius)
      grad.addColorStop(0, `rgba(${hot.join(',')},${0.95 * level})`)
      grad.addColorStop(0.3, `rgba(${hot.join(',')},${0.55 * level})`)
      grad.addColorStop(1, `rgba(${hot.join(',')},0)`)
      ctx.fillStyle = grad
      ctx.fillRect(gx - radius, gy - radius, radius * 2, radius * 2)
    }
  }
  ctx.globalAlpha = 0.16
  ctx.fillStyle = ctx.createPattern(grainTile(), 'repeat')!
  ctx.fillRect(0, 0, w, h)
  ctx.globalAlpha = 1
  const edge = ctx.createRadialGradient(w / 2, h / 2, Math.min(w, h) * 0.2, w / 2, h / 2, w * 0.62)
  edge.addColorStop(0, 'rgba(0,0,0,0)')
  edge.addColorStop(1, 'rgba(0,0,0,0.45)')
  ctx.fillStyle = edge
  ctx.fillRect(0, 0, w, h)
}

export function Stage() {
  const canvas = useRef<HTMLCanvasElement>(null)
  const time = useStore((s) => s.time)
  const length = useStore((s) => s.project.meta.durationMs)

  const channel = useStore((s) => (s.advanced && s.project.groups.length ? groupName(activeGroup(s)) : ''))

  useEffect(() => {
    let frame = 0
    let live = ''
    const draw = () => {
      const s = getState()
      const clips = [...s.project.clips].sort((a, b) => a.start - b.start)
      const color = colorAt(clips, s.playing ? nowMs() : s.time, activeGroup(s))
      drawShell(canvas.current!, color)
      // the dock takes a tint of the light while the song plays
      const tint = `rgb(${color.map(Math.round).join(',')})`
      if (tint !== live) {
        live = tint
        document.querySelector<HTMLElement>('.dock')?.style.setProperty('--live', tint)
      }
    }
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
  }, [])

  return (
    <section className="float stage" aria-label="Anteprima del braccialetto">
      <canvas ref={canvas} role="img" aria-label="Il colore che il braccialetto mostra al cursore" />
      <div className="stage-time num">
        <span>{formatTime(time)}</span>
        {channel && <span>{channel}</span>}
        <span>{length ? formatClock(length) : ''}</span>
      </div>
    </section>
  )
}

/* ---------- the dock ---------- */

const RATES = [1, 0.75, 0.5]
const TOOLS: { kind: ClipKind; label: string; icon: 'lightbulb' | 'autoAwesome' | 'bolt' }[] = [
  { kind: 'hold', label: 'Luce', icon: 'lightbulb' },
  { kind: 'effect', label: 'Effetto', icon: 'autoAwesome' },
  { kind: 'flash', label: 'Flash', icon: 'bolt' },
]

export function Dock() {
  const playing = useStore((s) => s.playing)
  const time = useStore((s) => s.time)
  const hasSong = useStore((s) => s.song !== null)
  const length = useStore((s) => s.project.meta.durationMs)
  const rate = useStore((s) => s.rate)
  const tool = useStore((s) => s.tool)
  const effect = useStore((s) => s.effect)
  const color = useStore((s) => s.color)
  const bpm = useStore((s) => s.project.bpm)
  const taps = useRef<number[]>([])
  const [bpmText, setBpmText] = useState(String(bpm))
  const [tempo, setTempo] = useState(false)
  const tempoRef = useRef<HTMLDivElement>(null)
  const dock = useRef<HTMLElement>(null)
  // the lanes and the toasts keep above it, however many rows it wraps to
  useLayoutEffect(() => {
    const el = dock.current!
    const observer = new ResizeObserver(() => {
      const dockRoom = el.offsetHeight + 32
      el.parentElement!.style.setProperty('--dock-room', `${dockRoom}px`)
      setState({ dockRoom })
    })
    observer.observe(el)
    return () => observer.disconnect()
  }, [])
  useEffect(() => setBpmText(String(bpm)), [bpm])
  useEffect(() => {
    if (!tempo) return
    const close = (e: Event) => {
      if (!tempoRef.current?.contains(e.target as Node)) setTempo(false)
    }
    window.addEventListener('pointerdown', close, true)
    return () => window.removeEventListener('pointerdown', close, true)
  }, [tempo])

  const pick = (c: string) => {
    setState({ color: c })
    if (getState().selection.length) recolorSelection(c)
  }
  const zoom = (factor: number) =>
    setState((s) => {
      const zoomTo = Math.min(800, Math.max(4, s.zoom * factor))
      const playhead = s.playing ? nowMs() : s.time
      const width = document.querySelector('.timeline')?.clientWidth ?? window.innerWidth
      return { zoom: zoomTo, scroll: Math.max(0, playhead - (width / 2) * (1000 / zoomTo)) }
    })
  const tap = () => {
    const now = performance.now()
    const list = taps.current.filter((t) => now - t < 2500).slice(-5)
    list.push(now)
    taps.current = list
    if (list.length >= 3) setBpm(60000 / ((list[list.length - 1] - list[0]) / (list.length - 1)))
  }

  return (
    <section ref={dock} className={`float dock${playing ? ' playing' : ''}`} aria-label="Riproduzione e strumenti">
      <div className="dock-section">
        <button className="play" onClick={togglePlay} disabled={!hasSong} aria-label={playing ? 'Pausa' : 'Riproduci'} title="Riproduci o pausa (Spazio)">
          <Icon name={playing ? 'pauseFill' : 'playArrowFill'} size={26} />
        </button>
        <div className="readout num" aria-live="off">
          {formatTime(time)} <span>/ {length ? formatClock(length) : '0:00'}</span>
        </div>
        <button className="chip-btn num" onClick={() => setRate(RATES[(RATES.indexOf(rate) + 1) % RATES.length])} title="Velocità di riproduzione">
          {rate === 1 ? '1×' : rate === 0.75 ? '¾×' : '½×'}
        </button>
        <div ref={tempoRef} className="tempo">
          <button className="chip-btn num" onClick={() => setTempo(!tempo)} aria-expanded={tempo} title="Tempo della canzone, per la griglia dei battiti">
            {bpm} BPM
          </button>
          {tempo && (
            <div className="float tempo-pop" role="dialog" aria-label="Tempo della canzone">
              <div className="bpm">
                <label htmlFor="bpm">BPM</label>
                <input
                  id="bpm"
                  className="num"
                  inputMode="numeric"
                  value={bpmText}
                  autoFocus
                  onChange={(e) => setBpmText(e.target.value)}
                  onBlur={() => (Number(bpmText) > 0 ? setBpm(Number(bpmText)) : setBpmText(String(bpm)))}
                  onKeyDown={(e) => e.key === 'Enter' && (e.target as HTMLInputElement).blur()}
                />
                <button className="chip-btn" onClick={tap} title="Batti a tempo almeno tre volte">Tap</button>
              </div>
              <button className="chip-btn" onClick={() => setBpm(bpm, Math.round(getState().playing ? nowMs() : getState().time))}>
                Primo battito al cursore
              </button>
            </div>
          )}
        </div>
      </div>
      <div className="dock-divider" />
      <div className="dock-section">
        <div className="segmented" role="group" aria-label="Cosa aggiungi con il doppio clic">
          {TOOLS.map((t) => (
            <button key={t.kind} aria-pressed={tool === t.kind} onClick={() => setState({ tool: t.kind })} title={`${t.label} (${t.kind === 'hold' ? 'H' : t.kind === 'effect' ? 'E' : 'F'})`}>
              <Icon name={t.icon} size={18} />
              {t.label}
            </button>
          ))}
        </div>
        {tool === 'effect' && (
          <select className="select" value={effect} onChange={(e) => setState({ effect: e.target.value as EffectName })} aria-label="Effetto">
            {EFFECTS.map((fx) => (
              <option key={fx} value={fx}>{EFFECT_LABELS[fx]}</option>
            ))}
          </select>
        )}
      </div>
      <div className="dock-divider dock-break" />
      <div className="swatches" role="group" aria-label="Colore">
        {PRESETS.map((c, i) => (
          <button
            key={c}
            className="swatch"
            style={{ background: c }}
            aria-pressed={color === c}
            aria-label={`Colore ${c}`}
            title={i < 9 ? `${c} (tasto ${i + 1})` : c}
            onClick={() => pick(c)}
          />
        ))}
        <label className="custom-color" title="Altro colore" style={PRESETS.includes(color as (typeof PRESETS)[number]) ? undefined : { background: color, borderStyle: 'solid' }}>
          <Icon name="add" size={16} />
          <input type="color" value={color.toLowerCase()} onChange={(e) => pick(snapColor(e.target.value))} aria-label="Scegli un altro colore" />
        </label>
      </div>
      <div className="dock-divider" />
      <div className="dock-section">
        <button className="icon-btn" onClick={() => zoom(1 / 1.5)} aria-label="Allontana" title="Allontana (-)">
          <Icon name="zoomOut" />
        </button>
        <button className="icon-btn" onClick={() => zoom(1.5)} aria-label="Avvicina" title="Avvicina (+)">
          <Icon name="zoomIn" />
        </button>
      </div>
    </section>
  )
}

/* ---------- inspector ---------- */

const KIND_LABEL: Record<ClipKind, string> = { hold: 'Luce', effect: 'Effetto', flash: 'Flash' }

export function Inspector() {
  const selection = useStore((s) => s.selection)
  const clips = useStore((s) => s.project.clips)
  const groups = useStore((s) => (s.advanced ? s.project.groups : null))
  const chosen = clips.filter((c) => selection.includes(c.id))
  if (!chosen.length) return null
  const first = chosen[0]
  const ids = chosen.map((c) => c.id)
  const same = <K extends keyof Clip>(key: K) => chosen.every((c) => c[key] === first[key])
  const kinds = new Set(chosen.map((c) => c.kind))
  const one = kinds.size === 1 ? first.kind : null
  const allLights = chosen.every((c) => laneOf(c) === 'lights')
  const outs = chosen.map(fadeOutOf)
  const turns = one === 'effect' && same('effect')

  return (
    <section className="float inspector" aria-label="Proprietà della selezione">
      <div className="panel-head">
        <div className="panel-title">
          {one ? KIND_LABEL[one] : 'Selezione'}
          {chosen.length > 1 && <span className="badge num">{chosen.length}</span>}
          {one === 'flash' && chosen.length === 1 && <span className="panel-meta num">{formatSeconds(first.duration, 2)}</span>}
        </div>
        <button className="icon-btn" onClick={deleteSelection} aria-label="Elimina" title="Elimina (Canc)">
          <Icon name="delete" />
        </button>
      </div>
      <div className="fields">
        {turns ? (
          <ColorsField clips={chosen} />
        ) : (
          <div className="field">
            <span className="label">Colore</span>
            <div className="color-field">
              <span className="color-dot" style={{ background: same('color') ? first.color : 'conic-gradient(red, yellow, lime, cyan, blue, magenta, red)' }}>
                <input type="color" value={first.color.toLowerCase()} onChange={(e) => updateClips(ids, { color: e.target.value })} aria-label="Colore" />
              </span>
              <span className="num">{same('color') ? first.color : 'Vari'}</span>
            </div>
          </div>
        )}
        {allLights && (
          <div className="field">
            <label htmlFor="kind">Tipo</label>
            <select id="kind" value={one ?? ''} onChange={(e) => updateClips(ids, { kind: e.target.value as ClipKind })}>
              {!one && <option value="">Vari</option>}
              <option value="hold">Luce fissa</option>
              <option value="effect">Effetto</option>
            </select>
          </div>
        )}
        {one === 'hold' && (
          <>
            <TimesField label="Dissolvenza in entrata" className="rs3" value={same('fade') ? first.fade : -1} onChange={(v) => updateClips(ids, { fade: v })} />
            <TimesField
              label="Dissolvenza in uscita"
              value={outs.every((v) => v === outs[0]) ? outs[0] : -1}
              max={Math.min(...chosen.map((c) => c.duration))}
              onChange={(v) => updateClips(ids, { fadeOut: v })}
            />
          </>
        )}
        {one === 'effect' && (
          <div className="field">
            <label htmlFor="fx">Effetto</label>
            <select id="fx" value={same('effect') ? first.effect : ''} onChange={(e) => updateClips(ids, { effect: e.target.value as EffectName })}>
              {!same('effect') && <option value="">Vari</option>}
              {EFFECTS.map((fx) => (
                <option key={fx} value={fx}>{EFFECT_LABELS[fx]}</option>
              ))}
            </select>
          </div>
        )}
        {one === 'flash' && (
          <>
            {chosen.length === 1 && <TimeField label="Inizio" value={first.start} onChange={(v) => updateClips(ids, { start: Math.max(0, v) })} />}
            <div className="field">
              <label htmlFor="chance">Probabilità</label>
              <select id="chance" value={same('chance') ? first.chance : ''} onChange={(e) => updateClips(ids, { chance: Number(e.target.value) })}>
                {!same('chance') && <option value="">Vari</option>}
                {CHANCES.map((c) => (
                  <option key={c} value={c}>{c}%</option>
                ))}
              </select>
            </div>
            <TimesField label="Attacco" className="rs3 rs4" value={same('attack') ? first.attack : -1} onChange={(v) => updateClips(ids, { attack: v })} />
            <TimesField label="Tenuta" value={same('sustain') ? first.sustain : -1} onChange={(v) => updateClips(ids, { sustain: v })} />
            <TimesField label="Rilascio" value={same('release') ? first.release : -1} onChange={(v) => updateClips(ids, { release: v })} />
          </>
        )}
        {one !== 'flash' && chosen.length === 1 && (
          <>
            <TimeField label="Inizio" className={turns ? undefined : 'rs3 rs4'} value={first.start} onChange={(v) => updateClips(ids, { start: Math.max(0, v) })} />
            <TimeField label="Durata" value={first.duration} seconds onChange={(v) => updateClips(ids, { duration: Math.max(50, v) })} />
          </>
        )}
        {one === 'effect' && <NumberField label="BPM dell'effetto" value={same('bpm') ? first.bpm : -1} min={20} max={400} onChange={(v) => updateClips(ids, { bpm: v })} />}
        {groups && groups.length > 0 && (
          <div className={fieldClass(one === 'flash' ? 'rs3' : undefined)}>
            <label htmlFor="channel">Canale</label>
            <select
              id="channel"
              value={same('group') ? first.group : ''}
              onChange={(e) => {
                const group = Number(e.target.value)
                updateClips(ids, { group })
                setState({ group })
              }}
            >
              {!same('group') && <option value="">Vari</option>}
              {[0, ...groups].map((g) => (
                <option key={g} value={g}>{groupName(g)}</option>
              ))}
            </select>
          </div>
        )}
      </div>
    </section>
  )
}

/** What the rainbow, fire and confetti show without colors. */
const OWN_COLORS: Partial<Record<EffectName, string>> = {
  rainbow: 'tutto l\'arcobaleno',
  fire: 'rosso e arancio a caso',
  confetti: 'colori a caso',
}

/** The colors an effect takes in turn: click one to change it. Effects with a color of their own keep at least one. */
function ColorsField({ clips }: { clips: Clip[] }) {
  const [adding, setAdding] = useState(false)
  const effect = clips[0].effect
  const lists = clips.map(shownColors)
  const list = lists[0]
  const mixed = lists.some((l) => l.join() !== list.join())
  const keeps = oneColor(effect) || effect === 'police'
  // one color is the effect's own
  const set = (colors: string[]) =>
    updateClips(clips.map((c) => c.id), oneColor(effect) ? { color: colors[0], colors: colors.length > 1 ? colors : [] } : { colors })
  const open = adding && list.length < MAX_COLORS
  return (
    <div
      className="field wide"
      onKeyDown={(e) => {
        if (e.key === 'Escape' && open) {
          e.stopPropagation()
          setAdding(false)
        }
      }}
    >
      <span className="label">Colori a turno{mixed ? ', diversi tra le selezionate' : ''}</span>
      <div className="color-list">
        {list.map((c, i) => (
          <span key={i} className="color-chip">
            <span className="color-dot" style={{ background: c }}>
              <input
                type="color"
                value={c.toLowerCase()}
                onChange={(e) => set(list.map((x, j) => (j === i ? snapColor(e.target.value) : x)))}
                aria-label={`Colore ${i + 1}, ${c}: cambialo`}
              />
            </span>
            {(!keeps || list.length > 1) && (
              <button className="chip-remove" onClick={() => set(list.filter((_, j) => j !== i))} aria-label={`Togli il colore ${i + 1}, ${c}`} title="Togli">
                <Icon name="close" size={12} />
              </button>
            )}
          </span>
        ))}
        {list.length < MAX_COLORS && (
          <button className="chip-add" onClick={() => setAdding(!open)} aria-expanded={open} aria-label="Aggiungi un colore" title="Aggiungi un colore">
            <Icon name="add" size={16} />
          </button>
        )}
        {!list.length && <span className="color-list-note">Nessuno: {OWN_COLORS[effect]}</span>}
      </div>
      {open && (
        <div className="swatches color-add" role="group" aria-label="Colori da aggiungere">
          {PRESETS.map((c) => (
            <button key={c} className="swatch" style={{ background: c }} aria-label={`Aggiungi ${c}`} title={c} onClick={() => set([...list, c])} />
          ))}
        </div>
      )}
    </div>
  )
}

type FieldProps<T> = { label: string; value: T; className?: string; onChange: (v: T) => void }

const fieldClass = (extra?: string) => (extra ? `field ${extra}` : 'field')

/** [max]: longer times are greyed out. */
function TimesField({ label, value, max = Infinity, className, onChange }: FieldProps<number> & { max?: number }) {
  const id = `f-${label}`
  return (
    <div className={fieldClass(className)}>
      <label htmlFor={id}>{label}</label>
      <select id={id} value={value} onChange={(e) => onChange(Number(e.target.value))}>
        {value === -1 && <option value={-1}>Vari</option>}
        {TIMES.map((t) => (
          <option key={t} value={t} disabled={t > max}>{t} ms</option>
        ))}
      </select>
    </div>
  )
}

function NumberField({ label, value, min, max, className, onChange }: FieldProps<number> & { min: number; max: number }) {
  const [text, setText] = useState(value < 0 ? '' : String(value))
  useEffect(() => setText(value < 0 ? '' : String(value)), [value])
  const id = `n-${label}`
  const done = () => {
    const v = Number(text)
    if (text !== '' && Number.isFinite(v)) onChange(Math.min(max, Math.max(min, Math.round(v))))
    else setText(value < 0 ? '' : String(value))
  }
  return (
    <div className={fieldClass(className)}>
      <label htmlFor={id}>{label}</label>
      <input id={id} className="num" inputMode="numeric" value={text} placeholder="Vari" onChange={(e) => setText(e.target.value)} onBlur={done} onKeyDown={(e) => e.key === 'Enter' && done()} />
    </div>
  )
}

function TimeField({ label, value, seconds, className, onChange }: FieldProps<number> & { seconds?: boolean }) {
  const show = (v: number) => (seconds ? (v / 1000).toFixed(2).replace('.', ',') : formatTime(v))
  const [text, setText] = useState(show(value))
  const [bad, setBad] = useState(false)
  useEffect(() => setText(show(value)), [value])
  const id = `t-${label}`
  const done = () => {
    try {
      const v = seconds ? Math.round(Number(text.replace(',', '.')) * 1000) : parseAt(text.replace(',', '.'))
      if (!Number.isFinite(v)) throw new Error()
      setBad(false)
      onChange(v)
    } catch {
      setBad(true)
    }
  }
  return (
    <div className={fieldClass(className)}>
      <label htmlFor={id}>{label}{seconds ? ' (s)' : ''}</label>
      <input id={id} className="num" value={text} aria-invalid={bad} onChange={(e) => setText(e.target.value)} onBlur={done} onKeyDown={(e) => e.key === 'Enter' && done()} />
    </div>
  )
}

/* ---------- macros ---------- */

function drawMacro(el: HTMLCanvasElement, clips: Clip[], length: number) {
  const dpr = window.devicePixelRatio || 1
  const w = el.clientWidth
  const h = el.clientHeight
  el.width = Math.round(w * dpr)
  el.height = Math.round(h * dpr)
  const ctx = el.getContext('2d')!
  ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
  ctx.fillStyle = '#121211'
  ctx.fillRect(0, 0, w, h)
  // a strip for each channel it has
  const groups = [...new Set(clips.map((c) => c.group ?? 0))].sort((a, b) => a - b)
  const sh = h / Math.max(1, groups.length)
  for (const c of clips) {
    const x = (c.start / length) * w
    const y = groups.indexOf(c.group ?? 0) * sh
    const cw = Math.max(2, (c.duration / length) * w)
    if (c.kind === 'effect') {
      for (let i = 0, sx = x; sx < x + cw; sx += 4, i++) {
        const [r, g, b] = c.effect === 'rainbow' ? hue(i * 30) : [0, 0, 0]
        ctx.fillStyle = c.effect === 'rainbow' ? `rgb(${r},${g},${b})` : c.color
        ctx.fillRect(sx, y, 2, sh)
      }
    } else {
      ctx.fillStyle = c.color
      ctx.fillRect(x, y, c.kind === 'hold' ? cw : 2, sh)
    }
  }
}

function MacroStrip({ clips, length }: { clips: Clip[]; length: number }) {
  const ref = useRef<HTMLCanvasElement>(null)
  useLayoutEffect(() => drawMacro(ref.current!, clips, length), [clips, length])
  return <canvas ref={ref} aria-hidden="true" />
}

export function Macros() {
  const macros = useStore((s) => s.macros)
  const hasSong = useStore((s) => s.song !== null || s.project.clips.length > 0)
  const [open, setOpen] = useState(true)
  const [confirm, setConfirm] = useState<string | null>(null)
  const [editing, setEditing] = useState<string | null>(null)
  if (!hasSong) return null

  return (
    <section className={`float macros${open ? '' : ' closed'}`} aria-label="Macro">
      <div className="panel-head">
        <div className="panel-title">Macro{macros.length > 0 && <span className="badge num">{macros.length}</span>}</div>
        <button className="icon-btn" onClick={() => setOpen(!open)} aria-expanded={open} aria-label={open ? 'Chiudi le macro' : 'Apri le macro'}>
          <Icon name={open ? 'chevronLeft' : 'bookmarks'} />
        </button>
      </div>
      {open && (macros.length === 0 ? (
        <p className="empty-note">Trascina sulla timeline per scegliere un pezzo della sequenza, poi tasto destro e Salva come macro.</p>
      ) : (
        <ul className="macro-list">
          {macros.map((m) => (
            <li
              key={m.id}
              className="macro"
              draggable
              onDragStart={(e) => {
                e.dataTransfer.setData('application/x-pixmob-macro', m.id)
                e.dataTransfer.effectAllowed = 'copy'
              }}
              title="Trascinala sulla timeline"
            >
              {editing === m.id ? (
                <input
                  className="macro-name"
                  defaultValue={m.name}
                  autoFocus
                  aria-label="Nome della macro"
                  onBlur={(e) => {
                    renameMacro(m.id, e.target.value)
                    setEditing(null)
                  }}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter') (e.target as HTMLInputElement).blur()
                    if (e.key === 'Escape') setEditing(null)
                  }}
                />
              ) : (
                <button className="macro-name" onDoubleClick={() => setEditing(m.id)} title="Doppio clic per rinominare">
                  {m.name}
                </button>
              )}
              <div className="macro-actions">
                {confirm === m.id ? (
                  <>
                    <button className="chip-btn" onClick={() => deleteMacro(m.id)}>Elimina</button>
                    <button className="chip-btn" onClick={() => setConfirm(null)}>No</button>
                  </>
                ) : (
                  <>
                    <button className="icon-btn" onClick={() => insertMacro(m, getState().playing ? nowMs() : getState().time)} aria-label={`Inserisci ${m.name} al cursore`} title="Inserisci al cursore">
                      <Icon name="add" />
                    </button>
                    <button className="icon-btn" onClick={() => setConfirm(m.id)} aria-label={`Elimina ${m.name}`} title="Elimina">
                      <Icon name="delete" />
                    </button>
                  </>
                )}
              </div>
              <span className="macro-meta num">{formatSeconds(m.length)}, {m.clips.length === 1 ? '1 elemento' : `${m.clips.length} elementi`}</span>
              <MacroStrip clips={m.clips} length={m.length} />
            </li>
          ))}
        </ul>
      ))}
    </section>
  )
}

/* ---------- context menu ---------- */

export function ContextMenu() {
  const menu = useStore((s) => s.menu)
  const hasSelection = useStore((s) => s.selection.length > 0 || (s.range !== null && s.range.end - s.range.start > 10))
  const clipboard = useStore((s) => s.clipboard.length > 0)
  const macros = useStore((s) => s.macros)
  const color = useStore((s) => s.color)
  const ref = useRef<HTMLDivElement>(null)
  const [pos, setPos] = useState({ x: 0, y: 0 })

  useLayoutEffect(() => {
    if (!menu || !ref.current) return
    const r = ref.current.getBoundingClientRect()
    setPos({ x: Math.min(menu.x, window.innerWidth - r.width - 8), y: Math.min(menu.y, window.innerHeight - r.height - 8) })
    ref.current.querySelector<HTMLButtonElement>('button:not(:disabled)')?.focus()
  }, [menu])

  useEffect(() => {
    if (!menu) return
    const close = (e: Event) => {
      if (ref.current && !ref.current.contains(e.target as Node)) setState({ menu: null })
    }
    window.addEventListener('pointerdown', close, true)
    return () => window.removeEventListener('pointerdown', close, true)
  }, [menu])

  if (!menu) return null
  const run = (action: () => void) => () => {
    setState({ menu: null })
    action()
  }
  const onKeyDown = (e: KeyboardEvent) => {
    const items = Array.from(ref.current!.querySelectorAll<HTMLButtonElement>('button:not(:disabled)'))
    const i = items.indexOf(document.activeElement as HTMLButtonElement)
    if (e.key === 'ArrowDown') items[(i + 1) % items.length]?.focus()
    else if (e.key === 'ArrowUp') items[(i - 1 + items.length) % items.length]?.focus()
    else if (e.key === 'Escape') setState({ menu: null })
    else return
    e.preventDefault()
    e.stopPropagation()
  }

  return (
    <div ref={ref} className="menu" role="menu" style={{ left: pos.x, top: pos.y }} onKeyDown={onKeyDown} onContextMenu={(e) => e.preventDefault()}>
      {hasSelection && (
        <>
          <button role="menuitem" onClick={run(() => setState({ dialog: 'macro' }))}>
            <Icon name="bookmarkAdd" /> Salva come macro <kbd>M</kbd>
          </button>
          <button role="menuitem" onClick={run(copySelection)}>
            <Icon name="contentCopy" /> Copia <kbd>Ctrl C</kbd>
          </button>
          <button role="menuitem" onClick={run(cutSelection)}>
            <Icon name="contentCut" /> Taglia <kbd>Ctrl X</kbd>
          </button>
          <button role="menuitem" onClick={run(duplicateSelection)}>
            <Icon name="add" /> Duplica dopo <kbd>Ctrl D</kbd>
          </button>
          <button role="menuitem" disabled={!getState().selection.length} onClick={run(() => recolorSelection(color))}>
            <span className="swatch" style={{ background: color, width: 18, height: 18 }} /> Colora col colore scelto
          </button>
          <button role="menuitem" disabled={!getState().selection.length} onClick={run(deleteSelection)}>
            <Icon name="delete" /> Elimina <kbd>Canc</kbd>
          </button>
          <hr />
        </>
      )}
      <button role="menuitem" disabled={!clipboard} onClick={run(() => paste(menu.at))}>
        <Icon name="contentPaste" /> Incolla qui <kbd>Ctrl V</kbd>
      </button>
      <button role="menuitem" onClick={run(() => addClip(getState().tool === 'flash' ? 'hold' : getState().tool, menu.at))}>
        <Icon name="lightbulb" /> Aggiungi luce qui
      </button>
      <button role="menuitem" onClick={run(() => addClip('flash', menu.at))}>
        <Icon name="bolt" /> Aggiungi flash qui
      </button>
      <button role="menuitem" onClick={run(() => seek(menu.at))}>
        <Icon name="musicNote" /> Porta qui il cursore
      </button>
      {macros.length > 0 && (
        <>
          <hr />
          <div className="menu-label">Inserisci macro qui</div>
          {macros.map((m) => (
            <button key={m.id} role="menuitem" onClick={run(() => insertMacro(m, menu.at))}>
              <Icon name="bookmarks" /> {m.name}
            </button>
          ))}
        </>
      )}
    </div>
  )
}

/* ---------- toast ---------- */

export function Toast() {
  const toast = useStore((s) => s.toast)
  const covered = useStore((s) => s.menu !== null || s.dialog !== null)
  return (
    <div role="status" aria-live="polite">
      {toast && !covered && (
        <div key={toast.id} className={`toast ${toast.tone}`}>
          {toast.text}
        </div>
      )}
    </div>
  )
}
