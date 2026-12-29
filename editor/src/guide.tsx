// The guide: how a show is made, and how a flash plays over the lights.
import { StrictMode, useEffect, useRef } from 'react'
import { createRoot } from 'react-dom/client'
import { KEYS } from './keys'
import { type Clip, formatSeconds, laneOf, makeClip } from './model'
import { type RGB, colorAt, css } from './preview'
import './guide.css'

interface Case {
  title: string
  /** ms shown */
  span: number
  clips: Clip[]
  caption: string
}

const CASES: Case[] = [
  {
    title: 'Un flash tra due luci',
    span: 1400,
    clips: [
      makeClip('hold', 0, '#00FC00', { duration: 466, fadeOut: 96 }),
      makeClip('flash', 420, '#8000FC', { sustain: 32 }),
      makeClip('hold', 930, '#00FC00', { duration: 470 }),
    ],
    caption: 'Il viola copre il verde che esce, poi sfuma nel verde che torna: quando la dissolvenza finisce, il verde è pieno.',
  },
  {
    title: 'Un flash sopra una luce piena',
    span: 1600,
    clips: [makeClip('hold', 0, '#CCAC00', { duration: 1600 }), makeClip('flash', 500, '#FCFCFC', { attack: 96, sustain: 192 })],
    caption: 'Il bianco entra dal giallo, resta pieno e sfuma di nuovo nel giallo.',
  },
  {
    title: 'Un flash sopra una luce che entra',
    span: 1600,
    clips: [makeClip('hold', 200, '#FC0000', { duration: 1400, fade: 960 }), makeClip('flash', 500, '#FCFCFC')],
    caption: 'Il bianco copre l’entrata del rosso e sfuma in lui. Finito il flash, il rosso finisce di entrare.',
  },
  {
    title: 'Una luce che parte sotto il flash',
    span: 1800,
    clips: [
      makeClip('hold', 0, '#0000FC', { duration: 700 }),
      makeClip('flash', 400, '#FCFCFC', { sustain: 480 }),
      makeClip('hold', 700, '#CC0078', { duration: 1100 }),
    ],
    caption: 'Il magenta parte mentre il flash è pieno: il flash resta sopra e sfuma nel magenta.',
  },
]

/** One row of an example: [color] at every ms of [span], one column a pixel. */
function Strip({ color, span, label, tall }: { color: (t: number) => RGB; span: number; label: string; tall?: boolean }) {
  const ref = useRef<HTMLCanvasElement>(null)
  useEffect(() => {
    const canvas = ref.current!
    const draw = () => {
      const scale = window.devicePixelRatio || 1
      const w = Math.max(1, Math.round(canvas.clientWidth * scale))
      canvas.width = w
      canvas.height = Math.round(canvas.clientHeight * scale)
      const g = canvas.getContext('2d')!
      for (let x = 0; x < w; x++) {
        g.fillStyle = css(color(((x + 0.5) / w) * span))
        g.fillRect(x, 0, 1, canvas.height)
      }
    }
    draw()
    const observer = new ResizeObserver(draw)
    observer.observe(canvas)
    return () => observer.disconnect()
  }, [color, span])
  return <canvas ref={ref} className={tall ? 'strip tall' : 'strip'} role="img" aria-label={label} />
}

function Example({ c }: { c: Case }) {
  const lights = c.clips.filter((x) => laneOf(x) === 'lights')
  const flashes = c.clips.filter((x) => laneOf(x) === 'flashes')
  const ticks = Array.from({ length: Math.floor(c.span / 500) + 1 }, (_, i) => i * 500)
  return (
    <figure className="case">
      <h3>{c.title}</h3>
      <div className="lanes">
        <span className="lane-name">Luci</span>
        <Strip color={(t) => colorAt(lights, t)} span={c.span} label="Le luci da sole" />
        <span className="lane-name">Flash</span>
        <Strip color={(t) => colorAt(flashes, t)} span={c.span} label="Il flash da solo, sul buio" />
        <span className="lane-name band">Braccialetto</span>
        <Strip color={(t) => colorAt(c.clips, t)} span={c.span} label="Cosa mostra il braccialetto" tall />
        <span />
        <div className="axis num" aria-hidden="true">
          {ticks.map((t) => (
            <span key={t} style={{ left: `${(t / c.span) * 100}%` }}>
              {formatSeconds(t)}
            </span>
          ))}
        </div>
      </div>
      <figcaption>{c.caption}</figcaption>
    </figure>
  )
}

function Guide() {
  return (
    <>
      <header className="guide-top">
        <span className="brand">Editor show PixMob</span>
        <a className="back" href="./">Apri l’editor</a>
      </header>
      <main className="guide">
        <h1>Guida</h1>
        <p className="lede">
          Uno show sono luci e flash lungo la canzone. Qui come si scrive, e cosa mostra il braccialetto quando un flash cade sopra una luce.
        </p>

        <section>
          <h2>Come si fa</h2>
          <ol className="steps">
            <li>Apri una canzone dal computer o da Navidrome, oppure importa uno show già fatto.</li>
            <li>
              Disegna: il doppio clic sulla timeline aggiunge quello che è scelto nel dock (Luce, Effetto o Flash), i tasti H, E e F lo aggiungono al cursore.
              Mentre la canzone suona, tieni premuto un tasto da 1 a 9 per una luce di quel colore finché lo tieni.
            </li>
            <li>Un passaggio che si ripete: selezionalo trascinando, tasto destro, Salva come macro. Poi inseriscilo dove torna.</li>
            <li>Guarda il risultato nell’anteprima del braccialetto, in alto a destra.</li>
            <li>
              Esporta per l’app e importa il file in PixMobCTRL da Impostazioni, Importa uno show. Titolo e artista devono essere quelli che mostra
              l’app musicale, Symfonium o Spotify.
            </li>
          </ol>
        </section>

        <section>
          <h2>Luci e flash</h2>
          <p>
            <strong>Luci.</strong> La corsia Luci tiene luci ed effetti, uno alla volta: una luce nuova taglia quella sotto. Una luce resta accesa per tutta la sua
            durata: può entrare con la Dissolvenza in entrata, poi è piena, e può uscire con la Dissolvenza in uscita. Un effetto conta come luce piena dall’inizio
            alla fine. Dove non c’è luce, il braccialetto è spento.
          </p>
          <p>
            <strong>Flash.</strong> La corsia Flash tiene i colpi singoli sopra le luci. Un flash entra (Attacco), resta pieno (Tenuta) e sfuma (Rilascio). Con la
            Probabilità sotto il 100% ogni braccialetto decide da sé se accendersi.
          </p>
        </section>

        <section>
          <h2>Canali</h2>
          <p>
            Ogni braccialetto sta su un canale, da 1 a 31: quelli dei Coldplay sono tra 2 e 9. Con <strong>Avanzata</strong>, in alto, la timeline ha una riga per
            tutti e una per ogni canale che aggiungi, così braccialetti diversi fanno luci diverse.
          </p>
          <ul>
            <li>
              Le luci di un canale coprono quelle per tutti, solo sui suoi braccialetti. Quando finiscono, il canale torna alla luce per tutti; con la Dissolvenza in
              uscita ci sfuma dentro.
            </li>
            <li>Un flash sulla riga Tutti arriva a ogni canale, uno sulla riga di un canale solo al suo.</li>
            <li>Una luce nuova va sulla riga che hai scelto. Per cambiarle canale trascinala su o giù, o usa Canale nel pannello.</li>
            <li>
              Aggiungi una riga per ogni canale che usi, anche vuota: finché un canale ha una luce sua, l’app manda le luci a un canale alla volta, e chi non ha una
              riga riceve solo i flash per tutti.
            </li>
          </ul>
          <p>
            Per sapere il canale di un braccialetto apri PixMobCTRL, Manuale, Avanzata, e tocca Trova canale: l’app prova i canali uno alla volta, e il numero scritto
            quando il braccialetto lampeggia ciano è il suo.
          </p>
        </section>

        <section>
          <h2>Flash sopra le luci</h2>
          <ul className="rules">
            <li>Il flash sta sempre sopra le luci: mentre entra, mentre è pieno e mentre sfuma.</li>
            <li>Sfumando passa nella luce che c’è quando finisce, in dissolvenza incrociata: alla fine la luce è piena. Sul buio sfuma nel buio.</li>
            <li>Una luce che parte o cambia sotto il flash aspetta che finisca. Se stava entrando o uscendo, riprende da dove il flash la lascia.</li>
            <li>Un flash nuovo prende il posto di quello in corso.</li>
          </ul>
          {CASES.map((c) => (
            <Example key={c.title} c={c} />
          ))}
        </section>

        <section>
          <h2>Sul braccialetto</h2>
          <p>
            Il braccialetto non sente niente mentre sfuma: un comando che arriva durante una dissolvenza va perso. L’app segue le stesse regole dell’anteprima e
            manda ogni comando quando il braccialetto può sentirlo:
          </p>
          <ul>
            <li>manda le luci che cadono sotto il flash quando il flash è finito;</li>
            <li>accorcia la dissolvenza di una luce quando nel frattempo arriva un flash, e la fa riprendere quando il flash finisce;</li>
            <li>accorcia la dissolvenza di un flash quando ne arriva un altro prima che finisca.</li>
          </ul>
          <p>
            Ogni comando impiega circa 70 ms ad arrivare. Quando più canali cambiano luce insieme, l’app li manda uno dopo l’altro: ogni canale in più aggiunge circa
            70 ms.
          </p>
          <p>
            Sfumando, il flash passa al colore di fondo del braccialetto. Quando quel colore cambia, l’app lo manda appena prima, così il flash non tarda: per circa
            70 ms può comparire quel colore, un po’ di più se i canali hanno luci diverse.
          </p>
          <p>
            Le dissolvenze accorciate prendono uno dei tempi del braccialetto (0, 32, 96, 192, 480, 960, 2400 e 3840 ms), quindi possono finire un po’ prima che
            nell’anteprima.
          </p>
        </section>

        <section>
          <h2>Tasti</h2>
          <dl className="keys">
            {KEYS.map(([k, v]) => (
              <div key={k}>
                <dt>
                  <kbd className="key">{k}</kbd>
                </dt>
                <dd>{v}</dd>
              </div>
            ))}
          </dl>
        </section>
      </main>
    </>
  )
}

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <Guide />
  </StrictMode>,
)
