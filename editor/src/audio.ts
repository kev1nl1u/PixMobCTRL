// Songs: tags from files, the waveform, and the owner's Navidrome through the Subsonic API.
import { md5 } from 'js-md5'

export interface Tags {
  title: string
  artist: string
  album: string
}

/** Title, artist and album from ID3v2 (MP3) or Vorbis comments (FLAC), else from "Artist - Title.ext". */
export async function readTags(file: File): Promise<Tags> {
  const head = new Uint8Array(await file.slice(0, 512 * 1024).arrayBuffer())
  const tags = id3(head) ?? flac(head)
  const fromName = file.name.replace(/\.[^.]+$/, '').split(' - ')
  return {
    title: tags?.title || fromName[fromName.length - 1].trim(),
    artist: tags?.artist || (fromName.length > 1 ? fromName[0].trim() : ''),
    album: tags?.album ?? '',
  }
}

function id3(b: Uint8Array): Tags | null {
  if (b[0] !== 0x49 || b[1] !== 0x44 || b[2] !== 0x33) return null
  const version = b[3]
  const size = ((b[6] & 0x7f) << 21) | ((b[7] & 0x7f) << 14) | ((b[8] & 0x7f) << 7) | (b[9] & 0x7f)
  const out: Tags = { title: '', artist: '', album: '' }
  let p = 10
  const stop = Math.min(10 + size, b.length)
  while (p + 10 <= stop) {
    const id = String.fromCharCode(b[p], b[p + 1], b[p + 2], b[p + 3])
    if (!/^[A-Z0-9]{4}$/.test(id)) break
    const len = version === 4
      ? ((b[p + 4] & 0x7f) << 21) | ((b[p + 5] & 0x7f) << 14) | ((b[p + 6] & 0x7f) << 7) | (b[p + 7] & 0x7f)
      : (b[p + 4] << 24) | (b[p + 5] << 16) | (b[p + 6] << 8) | b[p + 7]
    const body = b.subarray(p + 10, p + 10 + len)
    if (id === 'TIT2') out.title = text(body)
    if (id === 'TPE1') out.artist = text(body)
    if (id === 'TALB') out.album = text(body)
    p += 10 + len
  }
  return out
}

function text(body: Uint8Array): string {
  const encoding = body[0]
  const bytes = body.subarray(1)
  const label = encoding === 1 ? 'utf-16' : encoding === 2 ? 'utf-16be' : encoding === 3 ? 'utf-8' : 'latin1'
  return new TextDecoder(label).decode(bytes).replace(/\u0000.*$/s, '').trim()
}

function flac(b: Uint8Array): Tags | null {
  if (String.fromCharCode(b[0], b[1], b[2], b[3]) !== 'fLaC') return null
  const view = new DataView(b.buffer, b.byteOffset, b.byteLength)
  const out: Tags = { title: '', artist: '', album: '' }
  let p = 4
  while (p + 4 <= b.length) {
    const last = (b[p] & 0x80) !== 0
    const type = b[p] & 0x7f
    const len = (b[p + 1] << 16) | (b[p + 2] << 8) | b[p + 3]
    if (type === 4 && p + 4 + len <= b.length) {
      let q = p + 4
      const vendor = view.getUint32(q, true)
      q += 4 + vendor
      const count = view.getUint32(q, true)
      q += 4
      for (let i = 0; i < count && q + 4 <= b.length; i++) {
        const n = view.getUint32(q, true)
        const entry = new TextDecoder().decode(b.subarray(q + 4, q + 4 + n))
        q += 4 + n
        const [key, ...rest] = entry.split('=')
        const value = rest.join('=')
        if (key.toUpperCase() === 'TITLE') out.title = value
        if (key.toUpperCase() === 'ARTIST') out.artist = value
        if (key.toUpperCase() === 'ALBUM') out.album = value
      }
      return out
    }
    if (last) break
    p += 4 + len
  }
  return out
}

export interface Waveform {
  /** loudest sample per bucket, 0..1 */
  peaks: Float32Array
  bucketsPerSecond: number
  durationMs: number
}

export const BUCKETS_PER_SECOND = 200

export async function decodeWaveform(data: ArrayBuffer): Promise<Waveform> {
  const context = new OfflineAudioContext(1, 1, 44100)
  const audio = await context.decodeAudioData(data)
  const buckets = Math.ceil(audio.duration * BUCKETS_PER_SECOND)
  const peaks = new Float32Array(buckets)
  const size = audio.sampleRate / BUCKETS_PER_SECOND
  for (let ch = 0; ch < audio.numberOfChannels; ch++) {
    const samples = audio.getChannelData(ch)
    for (let i = 0; i < buckets; i++) {
      let max = 0
      const from = Math.floor(i * size)
      const to = Math.min(samples.length, Math.floor((i + 1) * size))
      for (let s = from; s < to; s++) {
        const v = Math.abs(samples[s])
        if (v > max) max = v
      }
      if (max > peaks[i]) peaks[i] = max
    }
  }
  let loudest = 0
  for (const v of peaks) loudest = Math.max(loudest, v)
  if (loudest > 0) for (let i = 0; i < peaks.length; i++) peaks[i] /= loudest
  return { peaks, bucketsPerSecond: BUCKETS_PER_SECOND, durationMs: audio.duration * 1000 }
}

export interface NavidromeLogin {
  server: string
  user: string
  token: string
  salt: string
}

export interface NavidromeSong {
  id: string
  title: string
  artist: string
  album: string
  durationMs: number
  coverArt?: string
}

const LOGIN_KEY = 'pixmob.navidrome'
const CLIENT = 'pixmob-editor'

export const savedLogin = (): NavidromeLogin | null => {
  try {
    const raw = localStorage.getItem(LOGIN_KEY)
    return raw ? (JSON.parse(raw) as NavidromeLogin) : null
  } catch {
    return null
  }
}

export const forgetLogin = () => {
  try {
    localStorage.removeItem(LOGIN_KEY)
  } catch {
    // nothing stored
  }
}

function params(login: NavidromeLogin, extra: Record<string, string> = {}) {
  return new URLSearchParams({ u: login.user, t: login.token, s: login.salt, v: '1.16.1', c: CLIENT, f: 'json', ...extra })
}

const base = (server: string) => server.replace(/\/+$/, '')

async function call(login: NavidromeLogin, method: string, extra: Record<string, string> = {}) {
  const response = await fetch(`${base(login.server)}/rest/${method}.view?${params(login, extra)}`)
  if (!response.ok) throw new Error(`Navidrome ha risposto ${response.status}`)
  const body = (await response.json())['subsonic-response']
  if (body?.status !== 'ok') throw new Error(body?.error?.message ?? 'Risposta non valida da Navidrome')
  return body
}

/** Checks the credentials and keeps only a token, never the password. */
export async function login(server: string, user: string, password: string): Promise<NavidromeLogin> {
  const salt = Array.from(crypto.getRandomValues(new Uint8Array(8)), (v) => v.toString(16).padStart(2, '0')).join('')
  const result: NavidromeLogin = { server: base(server), user, salt, token: md5(password + salt) }
  await call(result, 'ping')
  try {
    localStorage.setItem(LOGIN_KEY, JSON.stringify(result))
  } catch {
    // works for this visit only
  }
  return result
}

export async function search(login: NavidromeLogin, query: string): Promise<NavidromeSong[]> {
  const body = await call(login, 'search3', { query, songCount: '30', albumCount: '0', artistCount: '0' })
  const songs = (body.searchResult3?.song ?? []) as Array<Record<string, unknown>>
  return songs.map((s) => ({
    id: String(s.id),
    title: String(s.title ?? ''),
    artist: String(s.artist ?? ''),
    album: String(s.album ?? ''),
    durationMs: Number(s.duration ?? 0) * 1000,
    coverArt: s.coverArt ? String(s.coverArt) : undefined,
  }))
}

export const streamUrl = (login: NavidromeLogin, id: string) => `${base(login.server)}/rest/stream.view?${params(login, { id, format: 'raw' })}`

export const coverUrl = (login: NavidromeLogin, id: string) => `${base(login.server)}/rest/getCoverArt.view?${params(login, { id, size: '96' })}`
