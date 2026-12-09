import { describe, expect, it } from 'vitest'
import {
  compressedScale,
  formatAxisValue,
  formatTimelineDate,
  placeEvents,
  timelinePath,
  type Timeline,
} from '../app/utils/timeline'

const event = (
  id: string,
  start: number,
  end: number | null = null,
  trackId: string | null = null,
) => ({
  id,
  title: id,
  excerpt: '',
  start: { value: start, approximate: false },
  end: end === null ? null : { value: end, approximate: false },
  trackId,
  hasChildren: false,
})

describe('compressedScale', () => {
  it('garde l’ordre et compresse les très longs vides', () => {
    const scale = compressedScale([-5000, 10, 20, 30, 40])
    expect(scale.at(10)).toBeLessThan(scale.at(20))
    // −5000 → 10 serait 500 fois l'écart typique : ramené au plafond et marqué.
    expect(scale.at(10) - scale.at(-5000)).toBeLessThanOrEqual(160)
    expect(scale.breaks).toHaveLength(1)
    expect(scale.at(20) - scale.at(10)).toBeCloseTo(scale.at(30) - scale.at(20))
  })

  it('interpole entre deux dates (période traversant une coupure)', () => {
    const scale = compressedScale([0, 10, 20])
    expect(scale.at(15)).toBeCloseTo((scale.at(10) + scale.at(20)) / 2)
    expect(compressedScale([]).length).toBe(0)
    expect(compressedScale([7]).at(7)).toBe(0)
  })
})

describe('placeEvents', () => {
  it('range les événements par piste, piste par défaut en premier, sans chevauchement', () => {
    const timeline: Timeline = {
      parentId: 'p',
      parentTitle: 'P',
      upId: null,
      unit: 'minute',
      tracks: [{ id: 'a', title: 'A' }],
      events: [event('x', 0, 30, 'a'), event('y', 10, null, 'a'), event('z', 5, null, 'inconnue')],
      undated: [],
    }
    const { lanes, placed } = placeEvents(
      timeline,
      (v) => v,
      () => 5,
    )
    expect(lanes.map((l) => l.id)).toEqual([null, 'a'])
    const byId = Object.fromEntries(placed.map((p) => [p.event.id, p]))
    expect(byId.z!.lane).toBe(0)
    expect(byId.x!.lane).toBe(1)
    expect(byId.y!.column).toBe(1)
    expect(lanes[1]!.columns).toBe(2)
  })
})

describe('placeEvents, période', () => {
  it('réserve la place de l’étiquette après la fin d’une période', () => {
    const timeline: Timeline = {
      parentId: null,
      parentTitle: null,
      upId: null,
      unit: 'year',
      tracks: [],
      events: [event('p', 0, 10), event('q', 12)],
      undated: [],
    }
    const { placed } = placeEvents(
      timeline,
      (v) => v,
      () => 5,
    )
    expect(placed.find((p) => p.event.id === 'q')!.column).toBe(1)
  })
})

describe('formats', () => {
  it('affiche minutes, années signées et approximation', () => {
    expect(formatAxisValue(65, 'minute', false)).toBe('1 h 05')
    expect(formatAxisValue(15, 'minute', false)).toBe('15 min')
    expect(formatAxisValue(-300 * 365, 'day', true)).toBe('−300')
    expect(formatAxisValue(12 * 365 + 40, 'day', true)).toBe('12 · j41')
    expect(
      formatTimelineDate({ value: 120 * 365, approximate: true, precision: 'year' }, 'day', true),
    ).toBe("vers l'an 120")
    expect(formatTimelineDate({ value: 15, approximate: true }, 'minute', false)).toBe(
      'vers 15 min',
    )
    expect(formatAxisValue(3, 'day', false)).toBe('J+3')
    expect(formatAxisValue(2, 'year', false)).toBe('+2 ans')
    expect(formatTimelineDate({ value: 1, approximate: false, label: 'Aube' }, 'year', true)).toBe(
      'Aube',
    )
  })
})

describe('timelinePath', () => {
  it('garde le récit choisi dans les liens de frise', () => {
    expect(timelinePath()).toEqual({ path: '/chronologie', query: {} })
    expect(timelinePath('evenement-a', 'nuit-du-serment')).toEqual({
      path: '/chronologie/evenement-a',
      query: { recit: 'nuit-du-serment' },
    })
    expect(timelinePath(null, 'grande-bataille')).toEqual({
      path: '/chronologie',
      query: { recit: 'grande-bataille' },
    })
  })
})
