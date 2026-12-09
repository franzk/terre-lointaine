import { describe, expect, it } from 'vitest'
import { entryPath, formatDate, yearAndDay } from '../app/utils/editorial'

describe('formatDate', () => {
  it('affiche les dates à l’année près, négatives et approximatives', () => {
    expect(formatDate({ value: -30 * 365, approximate: true, precision: 'year' })).toBe(
      "vers l'an −30",
    )
    expect(formatDate({ value: 120 * 365, approximate: false, precision: 'year' })).toBe('an 120')
    expect(formatDate({ value: 0, approximate: false, precision: 'year' })).toBe('an 0')
  })

  it('affiche le jour de l’année (année de 365 jours)', () => {
    expect(formatDate({ value: 120 * 365 + 44, approximate: false })).toBe('an 120, jour 45')
    expect(formatDate({ value: -1, approximate: false })).toBe('an −1, jour 365')
    expect(yearAndDay(-365)).toEqual({ year: '−1', day: 1 })
  })

  it('préfère l’étiquette de l’auteur', () => {
    expect(formatDate({ value: 5, approximate: false, label: 'Fin de l’Âge clair' })).toBe(
      'Fin de l’Âge clair',
    )
    expect(formatDate({ value: 5, approximate: true, label: 'Âge clair' })).toBe(
      'Âge clair (approx.)',
    )
  })
})

describe('entryPath', () => {
  it('encode l’identifiant', () => {
    expect(entryPath('lieu-a')).toBe('/fiches/lieu-a')
  })
})
