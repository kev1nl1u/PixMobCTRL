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

  it('keeps fades on the edges they belong to', () => {
    const long = makeClip('hold', 0, '#FC0000', { duration: 10_000, fade: 960, fadeOut: 2400 })
    const inside = makeClip('hold', 4000, '#0000FC', { duration: 2000 })
    const reds = place([long], [inside]).filter((c) => c.color === '#FC0000')
    expect(reds.map((c) => [c.start, c.fade, c.fadeOut])).toEqual([[0, 960, 0], [6000, 0, 2400]])
    expect(cut([long], 8000, 10_000).map((c) => [c.fade, c.fadeOut])).toEqual([[0, 2400]])
    expect(cut([long], 0, 5000).map((c) => [c.fade, c.fadeOut])).toEqual([[960, 0]])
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

describe('fade-outs', () => {
  it('export as an off fading from the hold and round-trip', () => {
    const p = emptyProject()
    p.meta = { title: 'Fix You', artist: 'Coldplay', album: '', durationMs: 295_000 }
    p.clips = [
      makeClip('hold', 10_000, '#FCA008', { duration: 5000, fadeOut: 960 }),
      makeClip('hold', 15_000, '#FCFCFC', { duration: 1000, fadeOut: 3840 }),
      makeClip('hold', 20_000, '#CC0078', { duration: 4000 }),
    ]
    const [show] = toShow(p) as Array<{ cues: Array<Record<string, unknown>> }>
    expect(show.cues).toEqual([
      { at: '0:10.00', type: 'hold', color: '#FCA008' },
      { at: '0:14.04', type: 'off', fade: 960 },
      { at: '0:15.00', type: 'hold', color: '#FCFCFC' },
      // no longer than the hold
      { at: '0:15.04', type: 'off', fade: 960 },
      { at: '0:20.00', type: 'hold', color: '#CC0078' },
      { at: '0:24.00', type: 'off' },
    ])
    const back = fromShow(JSON.stringify([show])).project.clips
    expect(back.map((c) => [c.start, c.duration, c.fadeOut])).toEqual([[10_000, 5000, 960], [15_000, 1000, 960], [20_000, 4000, 0]])
  })

  it('come from the app shows, cut short by the next light', () => {
    const { project } = fromShow(JSON.stringify({
      title: 'Yellow',
      cues: [
        { at: '0:00.0', type: 'off' },
        { at: '0:10.0', type: 'hold', color: '#CCAC00' },
        { at: '0:20.0', type: 'off', fade: 2400 },
        { at: '0:21.0', type: 'hold', color: '#CC0078' },
        { at: '4:20.0', type: 'off', fade: 3840 },
      ],
    }))
    expect(project.clips.map((c) => [c.start, c.duration, c.fadeOut])).toEqual([[10_000, 10_960, 960], [21_000, 242_840, 3840]])
  })

  it('preview from the hold down to black', () => {
    const hold = makeClip('hold', 0, '#C80000', { duration: 2000, fadeOut: 960 })
    expect(colorAt([hold], 500)).toEqual([200, 0, 0])
    expect(colorAt([hold], 1520).map(Math.round)).toEqual([100, 0, 0])
    expect(colorAt([hold], 1999)[0]).toBeLessThan(1)
  })
})

describe('confetti', () => {
  it('exports its colors, only for confetti, and reads them back', () => {
    const p = emptyProject()
    p.meta = { title: 'Yellow', artist: 'Coldplay', album: '', durationMs: 0 }
    p.clips = [
      makeClip('effect', 0, '#FCFCFC', { duration: 4000, effect: 'confetti', colors: ['#CCAC00', '#cc0078'] }),
      makeClip('effect', 4000, '#FCFCFC', { duration: 4000, effect: 'strobe', colors: ['#CCAC00'] }),
    ]
    const [show] = toShow(p) as Array<{ cues: Array<Record<string, unknown>> }>
    expect(show.cues[0].colors).toEqual(['#CCAC00', '#CC0078'])
    expect(show.cues[1]).not.toHaveProperty('colors')
    const back = fromShow(JSON.stringify([show])).project.clips
    expect(back.map((c) => c.colors)).toEqual([['#CCAC00', '#CC0078'], []])
  })

  it('flashes the colors in turn, one a step', () => {
    // 120 BPM, two steps a beat: 250 ms a step
    const confetti = makeClip('effect', 1000, '#FCFCFC', { duration: 4000, effect: 'confetti', bpm: 120, colors: ['#C80000', '#0000C8', '#00C800'] })
    expect([1010, 1260, 1510, 1760].map((t) => colorAt([confetti], t))).toEqual([[200, 0, 0], [0, 0, 200], [0, 200, 0], [200, 0, 0]])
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
