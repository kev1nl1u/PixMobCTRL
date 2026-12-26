import { describe, expect, it } from 'vitest'
import { colorAt, hue } from './preview'
import { cut, emptyProject, formatAt, fromShow, makeClip, parseAt, place, snapColor, stamp, toShow } from './model'

describe('times', () => {
  it('reads and writes the app format', () => {
    expect(formatAt(88_370)).toBe('1:28.37')
    expect(formatAt(0)).toBe('0:00.00')
    expect(parseAt('1:28.37')).toBe(88_370)
    expect(parseAt(88.37)).toBe(88_370)
    expect(() => parseAt('1:x')).toThrow()
  })
})

describe('colors', () => {
  it('keeps 6 bits per channel', () => {
    expect(snapColor('#FFFFFF')).toBe('#FCFCFC')
    expect(snapColor('#cdab01')).toBe('#CCA800')
  })
  it('matches the app hue wheel', () => {
    expect(hue(0)).toEqual([252, 0, 0])
    expect(hue(360)).toEqual([252, 0, 0])
    expect(new Set(Array.from({ length: 12 }, (_, i) => hue(i * 30).join())).size).toBe(12)
  })
})

describe('placing', () => {
  it('overwrites lights and splits around a new one', () => {
    const long = makeClip('hold', 0, '#FC0000', { duration: 10_000 })
    const flash = makeClip('flash', 5000, '#FCFCFC')
    const inside = makeClip('hold', 4000, '#0000FC', { duration: 2000 })
    const result = place([long, flash], [inside])
    const lights = result.filter((c) => c.kind === 'hold').map((c) => [c.start, c.duration, c.color])
    expect(lights).toEqual([[0, 4000, '#FC0000'], [4000, 2000, '#0000FC'], [6000, 4000, '#FC0000']])
    expect(result.filter((c) => c.kind === 'flash')).toHaveLength(1)
  })

  it('cuts a passage and stamps it elsewhere', () => {
    const clips = [makeClip('hold', 1000, '#FC0000', { duration: 4000, fade: 960 }), makeClip('flash', 2500, '#FCFCFC')]
    const passage = cut(clips, 2000, 4000)
    expect(passage.map((c) => [c.kind, c.start, c.duration, c.fade])).toEqual([['hold', 0, 2000, 0], ['flash', 500, 576, 0]])
    expect(stamp(passage, 60_000).map((c) => c.start)).toEqual([60_000, 60_500])
  })
})

describe('app format', () => {
  it('exports lights ending dark and round-trips', () => {
    const p = emptyProject()
    p.meta = { title: 'Yellow', artist: 'Coldplay', album: '', durationMs: 267_000 }
    p.bpm = 87
    p.clips = [
      makeClip('hold', 33_400, '#CCAC00', { duration: 13_600, fade: 2400 }),
      makeClip('hold', 47_000, '#FCD400', { duration: 10_000 }),
      makeClip('effect', 70_000, '#FCD400', { duration: 5000, effect: 'twinkle', bpm: 87 }),
      makeClip('flash', 47_000, '#FFFFFF', { sustain: 192, release: 960 }),
    ]
    const [show] = toShow(p) as Array<{ cues: Array<Record<string, unknown>> } & Record<string, unknown>>
    expect(show.title).toBe('Yellow')
    expect(show.duration).toBe('4:27')
    expect(show.cues.map((c) => `${c.at} ${c.type}`)).toEqual([
      '0:33.40 hold', '0:47.00 hold', '0:47.00 flash', '0:57.00 off', '1:10.00 effect', '1:15.00 off',
    ])
    expect(show.cues[2]).toEqual({ at: '0:47.00', type: 'flash', color: '#FCFCFC', sustain: 192, release: 960 })

    const back = fromShow(JSON.stringify([show]))
    expect(back.skipped).toBe(0)
    expect(back.project.clips.map((c) => [c.kind, c.start, c.duration])).toEqual([
      ['hold', 33_400, 13_600], ['hold', 47_000, 10_000], ['flash', 47_000, 1152], ['effect', 70_000, 5000],
    ])
  })
})

describe('preview', () => {
  it('fades holds in and flashes back into them', () => {
    const hold = makeClip('hold', 0, '#C80000', { duration: 10_000, fade: 960 })
    const flash = makeClip('flash', 5000, '#0000C8')
    const clips = [hold, flash]
    expect(colorAt(clips, 480).map(Math.round)).toEqual([100, 0, 0])
    expect(colorAt(clips, 5050)).toEqual([0, 0, 200])
    expect(colorAt(clips, 9000)).toEqual([200, 0, 0])
    expect(colorAt(clips, 11_000)).toEqual([0, 0, 0])
  })
})
