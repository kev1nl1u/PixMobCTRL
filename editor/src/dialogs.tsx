import { type FormEvent, type ReactNode, useEffect, useRef, useState } from 'react'
import { loadNavidrome, saveMacro } from './actions'
import { type NavidromeLogin, type NavidromeSong, coverUrl, forgetLogin, login, savedLogin, search } from './audio'
import { Icon } from './Icon'
import { formatClock } from './model'
import { setState, useStore } from './store'

/** A native modal dialog that follows the store. */
function Dialog({ open, title, onClose, children }: { open: boolean; title: string; onClose: () => void; children: ReactNode }) {
  const ref = useRef<HTMLDialogElement>(null)
  useEffect(() => {
    const el = ref.current!
    if (open && !el.open) {
      el.showModal()
      // showModal() focuses the first button; the field to type in comes first
      const field = el.querySelector<HTMLInputElement>('[data-autofocus]')
      field?.focus()
      field?.select()
    }
    if (!open && el.open) el.close()
  }, [open])
  return (
    <dialog ref={ref} className="dialog" aria-label={title} onClose={onClose} onCancel={onClose}>
      {open && (
        <>
          <div className="dialog-head">
            <h2>{title}</h2>
            <button className="icon-btn" onClick={onClose} aria-label="Chiudi">
              <Icon name="close" />
            </button>
          </div>
          <div className="dialog-body">{children}</div>
        </>
      )}
    </dialog>
  )
}

const close = () => setState({ dialog: null })

export function NavidromeDialog() {
  const open = useStore((s) => s.dialog === 'navidrome')
  const [account, setAccount] = useState<NavidromeLogin | null>(savedLogin)
  return (
    <Dialog open={open} title="Cerca su Navidrome" onClose={close}>
      {account ? <Search account={account} onLogout={() => { forgetLogin(); setAccount(null) }} /> : <Login onDone={setAccount} />}
    </Dialog>
  )
}

function Login({ onDone }: { onDone: (l: NavidromeLogin) => void }) {
  const [server, setServer] = useState(window.location.origin)
  const [user, setUser] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const submit = async (e: FormEvent) => {
    e.preventDefault()
    setBusy(true)
    setError('')
    try {
      onDone(await login(server, user, password))
    } catch (err) {
      setError(`Accesso non riuscito: ${(err as Error).message}`)
    } finally {
      setBusy(false)
    }
  }
  return (
    <form onSubmit={submit} style={{ display: 'grid', gap: 14 }}>
      <p>Usa le credenziali di Navidrome. Resta salvato solo un gettone in questo browser, mai la password.</p>
      <div className="field">
        <label htmlFor="nd-server">Server</label>
        <input id="nd-server" value={server} onChange={(e) => setServer(e.target.value)} autoComplete="url" />
      </div>
      <div className="field-row">
        <div className="field">
          <label htmlFor="nd-user">Utente</label>
          <input id="nd-user" value={user} onChange={(e) => setUser(e.target.value)} autoComplete="username" required data-autofocus />
        </div>
        <div className="field">
          <label htmlFor="nd-pass">Password</label>
          <input id="nd-pass" type="password" value={password} onChange={(e) => setPassword(e.target.value)} autoComplete="current-password" required />
        </div>
      </div>
      {error && <div className="error-text" role="alert">{error}</div>}
      <div>
        <button className="btn primary" type="submit" disabled={busy}>
          {busy ? 'Collegamento…' : 'Collega'}
        </button>
      </div>
    </form>
  )
}

function Search({ account, onLogout }: { account: NavidromeLogin; onLogout: () => void }) {
  const [query, setQuery] = useState('Coldplay')
  const [songs, setSongs] = useState<NavidromeSong[] | null>(null)
  const [error, setError] = useState('')
  useEffect(() => {
    if (!query.trim()) {
      setSongs([])
      return
    }
    let stale = false
    const timer = setTimeout(() => {
      search(account, query.trim())
        .then((list) => {
          if (!stale) {
            setSongs(list)
            setError('')
          }
        })
        .catch((err) => !stale && setError((err as Error).message))
    }, 250)
    return () => {
      stale = true
      clearTimeout(timer)
    }
  }, [query, account])
  return (
    <>
      <div className="field">
        <label htmlFor="nd-q">Titolo, artista o album</label>
        <input id="nd-q" value={query} onChange={(e) => setQuery(e.target.value)} type="search" data-autofocus />
      </div>
      {error && <div className="error-text" role="alert">{error}</div>}
      {songs === null && !error && <p>Ricerca…</p>}
      {songs?.length === 0 && <p>Nessuna canzone trovata.</p>}
      {songs && songs.length > 0 && (
        <ul className="results">
          {songs.map((s) => (
            <li key={s.id}>
              <button onClick={() => loadNavidrome(account, s)}>
                {s.coverArt ? <img src={coverUrl(account, s.coverArt)} alt="" loading="lazy" /> : <span className="cover-blank" />}
                <span>
                  <span className="result-title">{s.title}</span>
                  <br />
                  <span className="result-sub">{s.artist}{s.album ? `, ${s.album}` : ''}</span>
                </span>
                <span className="result-sub num">{formatClock(s.durationMs)}</span>
              </button>
            </li>
          ))}
        </ul>
      )}
      <div>
        <button className="btn quiet" onClick={onLogout}>
          <Icon name="logout" size={18} /> Esci da {account.user}
        </button>
      </div>
    </>
  )
}

export function MacroDialog() {
  const open = useStore((s) => s.dialog === 'macro')
  const count = useStore((s) => s.macros.length)
  const [name, setName] = useState('')
  useEffect(() => {
    if (open) setName(`Macro ${count + 1}`)
  }, [open, count])
  return (
    <Dialog open={open} title="Salva come macro" onClose={close}>
      <form
        onSubmit={(e) => {
          e.preventDefault()
          saveMacro(name)
        }}
        style={{ display: 'grid', gap: 14 }}
      >
        <p>La macro resta disponibile per tutte le canzoni. Ogni volta che la inserisci diventa una copia a sé.</p>
        <div className="field">
          <label htmlFor="macro-name">Nome</label>
          <input id="macro-name" value={name} onChange={(e) => setName(e.target.value)} data-autofocus />
        </div>
        <div style={{ display: 'flex', gap: 10 }}>
          <button className="btn primary" type="submit">Salva macro</button>
          <button className="btn quiet" type="button" onClick={close}>Annulla</button>
        </div>
      </form>
    </Dialog>
  )
}

const KEYS: [string, string][] = [
  ['Spazio', 'Riproduci o metti in pausa'],
  ['Tieni premuto 1-9', 'Mentre suona: luce del colore 1-9 finché tieni premuto'],
  ['1-9', 'A canzone ferma: scegli il colore (e colora la selezione)'],
  ['F', 'Flash al cursore'],
  ['H, E', 'Luce o effetto al cursore'],
  ['Trascina', 'Seleziona un pezzo di sequenza'],
  ['Doppio clic', 'Aggiungi una luce o un flash'],
  ['Tasto destro', 'Menu: salva macro, copia, incolla, inserisci macro'],
  ['M', 'Salva la selezione come macro'],
  ['Ctrl C, X, V, D', 'Copia, taglia, incolla al cursore, duplica dopo'],
  ['Canc', 'Elimina la selezione'],
  ['Ctrl Z, Ctrl Y', 'Annulla, ripeti'],
  ['← →', 'Cursore indietro o avanti di un battito (Maiusc: una battuta)'],
  ['Alt mentre trascini', 'Senza aggancio a battiti e bordi'],
  ['Ctrl + rotella', 'Zoom; la rotella da sola scorre'],
  ['+ −', 'Zoom'],
]

export function HelpDialog() {
  const open = useStore((s) => s.dialog === 'help')
  return (
    <Dialog open={open} title="Scorciatoie" onClose={close}>
      <dl className="keys">
        {KEYS.map(([k, v]) => (
          <div key={k} style={{ display: 'contents' }}>
            <dt><kbd className="key">{k}</kbd></dt>
            <dd>{v}</dd>
          </div>
        ))}
      </dl>
    </Dialog>
  )
}
