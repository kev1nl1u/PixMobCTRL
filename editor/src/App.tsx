import { useEffect, useRef, useState } from 'react'
import {
  addClip,
  clearSelection,
  copySelection,
  copyShow,
  cutSelection,
  deleteSelection,
  duplicateSelection,
  exportShow,
  importShowFile,
  loadFile,
  nowMs,
  openExample,
  paste,
  recolorSelection,
  seek,
  selectAll,
  setMeta,
  togglePlay,
} from './actions'
import { HelpDialog, MacroDialog, NavidromeDialog } from './dialogs'
import { Icon } from './Icon'
import { PRESETS, emptyProject } from './model'
import { ContextMenu, Dock, Inspector, Macros, Stage, Toast } from './panels'
import { activeGroup, commit, getState, redo, setAdvanced, setState, shownGroups, undo, useStore } from './store'
import { Timeline, liveLight, setLiveLight } from './Timeline'

const playhead = () => (getState().playing ? nowMs() : getState().time)

export function App() {
  const audioInput = useRef<HTMLInputElement>(null)
  const showInput = useRef<HTMLInputElement>(null)
  const [dropping, setDropping] = useState(false)
  const hasWork = useStore((s) => s.song !== null || s.project.clips.length > 0)

  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      const target = e.target as HTMLElement
      if (target.closest('input, select, textarea, dialog[open]')) return
      const s = getState()
      const ctrl = e.ctrlKey || e.metaKey
      const digit = /^Digit([1-9])$/.exec(e.code)
      if (digit && !ctrl && !e.altKey) {
        e.preventDefault()
        const color = PRESETS[Number(digit[1]) - 1]
        if (s.playing) {
          if (!e.repeat && !liveLight) setLiveLight({ start: nowMs(), color })
        } else {
          setState({ color })
          recolorSelection(color)
        }
        return
      }
      const key = e.key.toLowerCase()
      if (ctrl && key === 'z') {
        e.preventDefault()
        if (e.shiftKey) redo()
        else undo()
      } else if (ctrl && key === 'y') {
        e.preventDefault()
        redo()
      } else if (ctrl && key === 'c') {
        if (copySelection()) e.preventDefault()
      } else if (ctrl && key === 'x') {
        e.preventDefault()
        cutSelection()
      } else if (ctrl && key === 'v') {
        e.preventDefault()
        paste(playhead())
      } else if (ctrl && key === 'd') {
        e.preventDefault()
        duplicateSelection()
      } else if (ctrl && key === 'a') {
        e.preventDefault()
        selectAll()
      } else if (ctrl) {
        return
      } else if (e.code === 'Space') {
        e.preventDefault()
        togglePlay()
      } else if (key === 'delete' || key === 'backspace') {
        e.preventDefault()
        deleteSelection()
      } else if (key === 'escape') {
        clearSelection()
      } else if (key === 'f') {
        addClip('flash', playhead())
      } else if (key === 'h') {
        addClip('hold', playhead())
      } else if (key === 'e') {
        addClip('effect', playhead())
      } else if (key === 'm') {
        if (s.selection.length || s.range) setState({ dialog: 'macro' })
      } else if (key === '?') {
        setState({ dialog: 'help' })
      } else if (key === '+' || key === '=') {
        setState({ zoom: Math.min(800, s.zoom * 1.5) })
      } else if (key === '-') {
        setState({ zoom: Math.max(4, s.zoom / 1.5) })
      } else if (key === 'arrowleft' || key === 'arrowright') {
        e.preventDefault()
        const beat = 60000 / (s.project.bpm || 120)
        const step = (e.shiftKey ? 4 : 1) * beat * (key === 'arrowleft' ? -1 : 1)
        seek(playhead() + step)
      } else if ((key === 'arrowup' || key === 'arrowdown') && s.advanced) {
        e.preventDefault()
        const groups = shownGroups(s)
        const group = groups[groups.indexOf(activeGroup(s)) + (key === 'arrowup' ? -1 : 1)]
        if (group !== undefined) setState({ group })
      } else if (key === 'home') {
        seek(0)
      } else if (key === 'end') {
        seek(Number.POSITIVE_INFINITY)
      }
    }
    const onKeyUp = (e: KeyboardEvent) => {
      const live = liveLight
      if (!live || !/^Digit[1-9]$/.test(e.code)) return
      setLiveLight(null)
      const duration = Math.round(nowMs() - live.start)
      if (duration >= 60) addClip('hold', live.start, { color: live.color, duration })
    }
    window.addEventListener('keydown', onKeyDown)
    window.addEventListener('keyup', onKeyUp)
    return () => {
      window.removeEventListener('keydown', onKeyDown)
      window.removeEventListener('keyup', onKeyUp)
    }
  }, [])

  const openAudio = () => audioInput.current?.click()
  const openShow = () => showInput.current?.click()

  return (
    <div className="app">
      <TopBar onAudio={openAudio} onShow={openShow} />
      <main
        className={`workspace${dropping ? ' dropping' : ''}`}
        onDragOver={(e) => {
          if (e.dataTransfer.types.includes('Files')) {
            e.preventDefault()
            setDropping(true)
          }
        }}
        onDragLeave={(e) => {
          if (e.currentTarget === e.target) setDropping(false)
        }}
        onDrop={(e) => {
          setDropping(false)
          const file = e.dataTransfer.files?.[0]
          if (file && !e.defaultPrevented) {
            e.preventDefault()
            void loadFile(file)
          }
        }}
      >
        <Timeline />
        {!hasWork && <Welcome onAudio={openAudio} onShow={openShow} />}
        {hasWork && (
          <>
            <Stage />
            <Inspector />
            <Macros />
            <Dock />
          </>
        )}
        <ContextMenu />
        <Toast />
      </main>
      <input ref={audioInput} type="file" accept="audio/*,.flac,.mp3,.m4a,.ogg,.opus,.wav" hidden onChange={(e) => {
        const file = e.target.files?.[0]
        if (file) void loadFile(file)
        e.target.value = ''
      }} />
      <input ref={showInput} type="file" accept=".json,application/json" hidden onChange={(e) => {
        const file = e.target.files?.[0]
        if (file) void importShowFile(file)
        e.target.value = ''
      }} />
      <NavidromeDialog />
      <MacroDialog />
      <HelpDialog />
    </div>
  )
}

function TopBar({ onAudio, onShow }: { onAudio: () => void; onShow: () => void }) {
  const meta = useStore((s) => s.project.meta)
  const hasWork = useStore((s) => s.song !== null || s.project.clips.length > 0)
  const advanced = useStore((s) => s.advanced)
  const [more, setMore] = useState(false)
  const moreRef = useRef<HTMLDivElement>(null)
  useEffect(() => {
    if (!more) return
    const close = (e: Event) => {
      if (!moreRef.current?.contains(e.target as Node)) setMore(false)
    }
    window.addEventListener('pointerdown', close, true)
    return () => window.removeEventListener('pointerdown', close, true)
  }, [more])

  return (
    <header className="topbar">
      {hasWork ? (
        <div className="song-fields">
          <input
            id="song-title"
            className="title-input"
            value={meta.title}
            placeholder="Titolo"
            aria-label="Titolo della canzone, come lo mostra l’app musicale"
            onChange={(e) => setMeta({ title: e.target.value })}
          />
          <input
            className="artist-input"
            value={meta.artist}
            placeholder="Artista"
            aria-label="Artista"
            onChange={(e) => setMeta({ artist: e.target.value })}
          />
        </div>
      ) : (
        <div className="brand">Editor show PixMob</div>
      )}
      <div className="spacer" />
      {hasWork && (
        <button className="btn quiet" aria-pressed={advanced} onClick={() => setAdvanced(!advanced)} aria-label="Avanzata" title="Modalità avanzata: luci diverse per ogni canale dei braccialetti">
          <Icon name="tune" size={18} /> <span className="label">Avanzata</span>
        </button>
      )}
      <button className="btn quiet" onClick={onAudio} aria-label="Apri canzone" title="Apri una canzone dal computer">
        <Icon name="folderOpen" size={18} /> <span className="label">Apri canzone</span>
      </button>
      <button className="btn quiet" onClick={() => setState({ dialog: 'navidrome' })} aria-label="Navidrome" title="Cerca una canzone su Navidrome">
        <Icon name="search" size={18} /> <span className="label">Navidrome</span>
      </button>
      <button className="btn quiet" onClick={onShow} aria-label="Importa show" title="Apri uno show esportato o dell'app">
        <Icon name="fileOpen" size={18} /> <span className="label">Importa show</span>
      </button>
      {hasWork && (
        <button className="btn primary" onClick={exportShow} aria-label="Esporta per l'app" title="Scarica lo show da importare nell'app">
          <Icon name="download" size={18} /> <span className="label">Esporta per l'app</span>
        </button>
      )}
      <div ref={moreRef} style={{ position: 'relative' }}>
        <button className="icon-btn" onClick={() => setMore(!more)} aria-haspopup="menu" aria-expanded={more} aria-label="Altro">
          <Icon name="moreHoriz" />
        </button>
        {more && (
          <div className="menu" role="menu" style={{ position: 'absolute', right: 0, top: 46 }}>
            <button role="menuitem" disabled={!hasWork} onClick={() => { setMore(false); void copyShow() }}>
              <Icon name="contentCopy" /> Copia il JSON
            </button>
            <button role="menuitem" onClick={() => { setMore(false); undo() }}>
              <Icon name="undo" /> Annulla <kbd>Ctrl Z</kbd>
            </button>
            <button role="menuitem" onClick={() => { setMore(false); redo() }}>
              <Icon name="redo" /> Ripeti <kbd>Ctrl Y</kbd>
            </button>
            <a role="menuitem" href="guida.html" target="_blank" rel="noopener" onClick={() => setMore(false)}>
              <Icon name="help" /> Guida
            </a>
            <button role="menuitem" onClick={() => { setMore(false); setState({ dialog: 'help' }) }}>
              <Icon name="keyboard" /> Scorciatoie <kbd>?</kbd>
            </button>
            <hr />
            <button role="menuitem" disabled={!hasWork} onClick={() => { setMore(false); commit((p) => ({ ...emptyProject(), meta: p.meta, bpm: p.bpm, beatOffset: p.beatOffset, groups: p.groups }), { selection: [], range: null }) }}>
              <Icon name="delete" /> Svuota la sequenza
            </button>
          </div>
        )}
      </div>
    </header>
  )
}

interface Example {
  title: string
  artist: string
  color: string
  path: string
}

function Welcome({ onAudio, onShow }: { onAudio: () => void; onShow: () => void }) {
  const [examples, setExamples] = useState<Example[]>([])
  useEffect(() => {
    fetch(`${import.meta.env.BASE_URL}shows/index.json`)
      .then((r) => (r.ok ? r.json() : []))
      .then(setExamples)
      .catch(() => setExamples([]))
  }, [])
  return (
    <div className="welcome">
      <div className="welcome-card">
        <h1>Trascina qui una canzone</h1>
        <p>Un MP3 o un FLAC dal computer, oppure cercala sulla tua Navidrome. Poi disegna le luci lungo la canzone ed esportale per l'app.</p>
        <div className="welcome-actions">
          <button className="btn primary" onClick={onAudio}>
            <Icon name="folderOpen" size={18} /> Apri canzone
          </button>
          <button className="btn" onClick={() => setState({ dialog: 'navidrome' })}>
            <Icon name="search" size={18} /> Cerca su Navidrome
          </button>
          <button className="btn quiet" onClick={onShow}>
            <Icon name="fileOpen" size={18} /> Importa uno show
          </button>
        </div>
        {examples.length > 0 && (
          <div className="examples">
            <span className="examples-label">Oppure parti da uno show dell'app, poi carica la sua canzone:</span>
            <div className="example-list">
              {examples.map((x) => (
                <button key={x.path} className="example" onClick={() => void openExample(`${import.meta.env.BASE_URL}${x.path}`)}>
                  <i style={{ background: x.color }} aria-hidden="true" />
                  {x.title}
                </button>
              ))}
            </div>
          </div>
        )}
        <p className="small-note">Per disegnare le luci serve uno schermo grande e un mouse.</p>
      </div>
    </div>
  )
}
