import { describe, expect, it } from 'vitest'
import { colorAt, hue } from './preview'
import { type Clip, type EffectName, type Project, cut, emptyProject, formatAt, fromShow, makeClip, parseAt, place, shownColors, snapColor, stamp, toShow } from './model'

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

describe('colors in turn', () => {
  it('exports them for effects, and reads them back', () => {
    const p = emptyProject()
    p.meta = { title: 'Yellow', artist: 'Coldplay', album: '', durationMs: 0 }
    p.clips = [
      makeClip('effect', 0, '#FCFCFC', { duration: 4000, effect: 'confetti', colors: ['#CCAC00', '#cc0078'] }),
      makeClip('hold', 4000, '#FCFCFC', { duration: 4000, colors: ['#CCAC00'] }),
      makeClip('effect', 8000, '#00A4CC', { duration: 4000, effect: 'pulse', colors: ['#00A4CC', '#FCA008'] }),
    ]
    const [show] = toShow(p) as Array<{ cues: Array<Record<string, unknown>> }>
    expect(show.cues[0].colors).toEqual(['#CCAC00', '#CC0078'])
    expect(show.cues[1]).not.toHaveProperty('colors')
    expect(show.cues[2]).toMatchObject({ effect: 'pulse', color: '#00A4CC', colors: ['#00A4CC', '#FCA008'] })
    const back = fromShow(JSON.stringify([show])).project.clips
    expect(back.map((c) => c.colors)).toEqual([['#CCAC00', '#CC0078'], [], ['#00A4CC', '#FCA008']])
  })

  it('flashes the colors in turn, one a step', () => {
    // 120 BPM, two steps a beat: 250 ms a step
    const confetti = makeClip('effect', 1000, '#FCFCFC', { duration: 4000, effect: 'confetti', bpm: 120, colors: ['#C80000', '#0000C8', '#00C800'] })
    expect([1010, 1260, 1510, 1760].map((t) => colorAt([confetti], t))).toEqual([[200, 0, 0], [0, 0, 200], [0, 200, 0], [200, 0, 0]])
  })

  it('goes through them in every effect, one a step', () => {
    const colors = ['#C80000', '#0000C8']
    const fx = (effect: EffectName, list = colors) => makeClip('effect', 1000, '#00C800', { id: effect, duration: 20_000, effect, bpm: 120, colors: list })
    // 120 BPM: strobe, pulse and rainbow step once a beat, police and fire twice; each sampled at full light
    const at = (clip: Clip, times: number[]) => times.map((t) => colorAt([clip], t))
    const turns = [[200, 0, 0], [0, 0, 200], [200, 0, 0]]
    expect(at(fx('strobe'), [1010, 1510, 2010])).toEqual(turns)
    expect(at(fx('pulse'), [1200, 1700, 2200])).toEqual(turns)
    expect(at(fx('rainbow'), [1300, 1800, 2300])).toEqual(turns)
    expect(at(fx('police'), [1010, 1260, 1510])).toEqual(turns)
    expect(at(fx('fire'), [1110, 1360, 1610])).toEqual(turns)
    // the rainbow fades from one into the next
    expect(colorAt([fx('rainbow')], 1596)).toEqual([100, 0, 100])
    // their own without a list
    expect(colorAt([fx('pulse', [])], 1700)).toEqual([0, 200, 0])
    expect(colorAt([fx('police', [])], 1260)).toEqual([0, 0, 252])
    // twinkle and glow light by chance, each step in its color
    for (const effect of ['twinkle', 'glow'] as const) {
      const clip = fx(effect)
      const lit = Array.from({ length: 2000 }, (_, i) => colorAt([clip], 1000 + i * 10)).filter(([r, , b]) => r + b > 0)
      expect(lit.every(([r, g, b]) => g === 0 && (r === 0 || b === 0))).toBe(true)
      expect(lit.some(([r]) => r > 0) && lit.some(([, , b]) => b > 0)).toBe(true)
    }
  })

  it('shows an effect\'s own colors without a list', () => {
    const fx = (effect: EffectName) => makeClip('effect', 0, '#00C800', { effect })
    expect(shownColors(fx('glow'))).toEqual(['#00C800'])
    expect(shownColors(fx('police'))).toEqual(['#FC0000', '#0000FC'])
    expect(shownColors(fx('rainbow'))).toEqual([])
    expect(shownColors({ ...fx('fire'), colors: ['#CCAC00'] })).toEqual(['#CCAC00'])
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

describe('flashes over lights', () => {
  const green = '#00FC00'
  const purple = '#8000FC'
  it('a flash fades into the light that comes after it', () => {
    // as in Breakaway: green, its fade-out, a purple flash, green again as the flash fades
    const clips = [
      makeClip('hold', 0, green, { duration: 466, fadeOut: 96 }),
      makeClip('flash', 420, purple, { sustain: 32 }),
      makeClip('hold', 930, green, { duration: 466 }),
    ]
    expect(colorAt(clips, 440)).toEqual([128, 0, 252])
    expect(colorAt(clips, 692).map(Math.round)).toEqual([64, 126, 126])
    expect(colorAt(clips, 931)[1]).toBeGreaterThan(250)
    expect(colorAt(clips, 932)).toEqual([0, 252, 0])
  })
  it('covers a full light all through and fades back into it', () => {
    const clips = [makeClip('hold', 0, '#C80000', { duration: 5000 }), makeClip('flash', 2000, '#FCFCFC', { attack: 192 })]
    // it comes in from the light
    expect(colorAt(clips, 2096).map(Math.round)).toEqual([226, 126, 126])
    expect(colorAt(clips, 2200)).toEqual([252, 252, 252])
    expect(colorAt(clips, 2528).map(Math.round)).toEqual([226, 126, 126])
    expect(colorAt(clips, 2768)).toEqual([200, 0, 0])
  })
  it('a light coming in goes on from where the flash leaves it', () => {
    const clips = [makeClip('hold', 1000, '#C80000', { duration: 3000, fade: 960 }), makeClip('flash', 1100, '#FCFCFC')]
    // fading into the light as it stands when the flash ends, at 1676
    expect(colorAt(clips, 1436).map(Math.round)).toEqual([196, 126, 126])
    expect(colorAt(clips, 1676).map(Math.round)).toEqual([141, 0, 0])
    expect(colorAt(clips, 2000)).toEqual([200, 0, 0])
  })
  it('covers an effect too, and a newer flash replaces it', () => {
    const strobe: Clip = makeClip('effect', 0, '#C80000', { effect: 'strobe', bpm: 60, duration: 4000 })
    expect(colorAt([strobe, makeClip('flash', 1500, '#FCFCFC')], 1700)[1]).toBeGreaterThan(100)
    const flashes = [makeClip('flash', 1000, '#FCFCFC', { sustain: 2400 }), makeClip('flash', 1500, '#0000C8', { sustain: 32, release: 32 })]
    expect(colorAt(flashes, 1520)).toEqual([0, 0, 200])
    expect(colorAt(flashes, 1600)).toEqual([0, 0, 0])
  })
})

describe('channels', () => {
  const show = (p: Project) => toShow(p)[0] as { groups?: number[]; cues: Array<Record<string, unknown>> }
  it('keep their lights apart', () => {
    const all = makeClip('hold', 0, '#CCAC00', { duration: 10_000 })
    const own = makeClip('hold', 2000, '#CC0078', { duration: 3000, group: 3 })
    expect(place([all], [own]).map((c) => [c.group, c.start, c.duration])).toEqual([[0, 0, 10_000], [3, 2000, 3000]])
  })
  it('are listed in the show and round-trip', () => {
    const p = { ...emptyProject(), groups: [3, 8], clips: [
      makeClip('hold', 0, '#CCAC00', { duration: 10_000 }),
      makeClip('hold', 2000, '#CC0078', { duration: 3000, fadeOut: 480, group: 3 }),
    ] }
    expect(show(p).groups).toEqual([3, 8])
    expect(show(p).cues).toEqual([
      { at: '0:00.00', type: 'hold', color: '#CCAC00' },
      { at: '0:02.00', type: 'hold', color: '#CC0078', group: 3 },
      { at: '0:04.52', type: 'off', fade: 480, group: 3 },
      { at: '0:10.00', type: 'off' },
    ])
    const back = fromShow(JSON.stringify(toShow(p))).project
    expect(back.groups).toEqual([3, 8])
    expect(back.clips.map((c) => [c.group, c.start, c.duration, c.fadeOut])).toEqual([[0, 0, 10_000, 0], [3, 2000, 3000, 480]])
  })
  it('read a show without the list as one row', () => {
    const { project } = fromShow(JSON.stringify({ title: 'x', cues: [{ at: 0, type: 'hold', color: '#FC0000', group: 8 }, { at: 2, type: 'hold', color: '#0000FC' }, { at: 4, type: 'off' }] }))
    expect(project.groups).toEqual([8])
    expect(project.clips.map((c) => [c.group, c.start, c.duration])).toEqual([[8, 0, 2000], [0, 2000, 2000]])
  })
  it('read a black hold as dark, and as a light on a listed channel', () => {
    const cues = [{ at: 0, type: 'hold', color: '#FC0000', group: 8 }, { at: 2, type: 'hold', color: '#000000', fade: 480, group: 8 }]
    const read = (extra: object) => fromShow(JSON.stringify({ title: 'x', duration: '0:04', cues, ...extra })).project.clips.map((c) => [c.color, c.duration, c.fadeOut])
    expect(read({})).toEqual([['#FC0000', 2480, 480]])
    expect(read({ groups: [8] })).toEqual([['#FC0000', 2000, 0], ['#000000', 2000, 0]])
  })
  it('preview: own lights cover the ones for all, and fade out into them', () => {
    const clips = [
      makeClip('hold', 0, '#C80000', { duration: 10_000 }),
      makeClip('hold', 2000, '#0000C8', { duration: 3000, fadeOut: 480, group: 3 }),
      makeClip('flash', 7000, '#FCFCFC', { group: 3 }),
      makeClip('flash', 8000, '#FCFCFC'),
    ]
    expect(colorAt(clips, 3000, 3)).toEqual([0, 0, 200])
    expect(colorAt(clips, 3000, 8)).toEqual([200, 0, 0])
    expect(colorAt(clips, 4760, 3).map(Math.round)).toEqual([100, 0, 100])
    expect(colorAt(clips, 5000, 3)).toEqual([200, 0, 0])
    expect([colorAt(clips, 7010, 3), colorAt(clips, 7010, 8)]).toEqual([[252, 252, 252], [200, 0, 0]])
    expect(colorAt(clips, 8010, 8)).toEqual([252, 252, 252])
  })
  it('an effect for all takes over at once', () => {
    const strobe = makeClip('effect', 0, '#C80000', { effect: 'strobe', bpm: 60, duration: 10_000 })
    const own = makeClip('hold', 2000, '#0000C8', { duration: 3000, fadeOut: 960, group: 3 })
    expect(colorAt([strobe, own], 4100, 3)).toEqual([200, 0, 0])
  })
  it('a light for all that starts as an own one ends comes in from it', () => {
    const clips = [
      makeClip('hold', 0, '#C80000', { duration: 5000 }),
      makeClip('hold', 2000, '#0000C8', { duration: 3000, group: 3 }),
      makeClip('hold', 5000, '#00C800', { duration: 3000, fade: 960 }),
    ]
    expect(colorAt(clips, 5480, 3).map(Math.round)).toEqual([0, 100, 100])
    expect(colorAt(clips, 5480, 8).map(Math.round)).toEqual([100, 100, 0])
    expect(colorAt(clips, 5960, 3)).toEqual([0, 200, 0])
  })
})
