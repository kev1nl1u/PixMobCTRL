// Copies the app's bundled shows into public/shows, with an index for the welcome screen.
import { mkdirSync, readFileSync, readdirSync, writeFileSync } from 'node:fs'

const from = new URL('../../app/src/main/assets/shows/', import.meta.url)
const to = new URL('../public/shows/', import.meta.url)
mkdirSync(to, { recursive: true })
const index = []
for (const name of readdirSync(from).filter((n) => n.endsWith('.json')).sort()) {
  const text = readFileSync(new URL(name, from), 'utf8')
  const show = JSON.parse(text)[0]
  const file = name.replace(/[^\w.-]+/g, '-').toLowerCase()
  writeFileSync(new URL(file, to), text)
  // the color the show holds longest, for its chip
  const cues = show.cues ?? []
  const color = cues.find((c) => c.type === 'hold' && c.color && c.color !== '#FCFCFC')?.color ?? '#FCFCFC'
  index.push({ title: show.title, artist: show.artist, color, path: `shows/${file}` })
}
writeFileSync(new URL('index.json', to), JSON.stringify(index, null, 2) + '\n')
console.log(`${index.length} shows`)
