import { describe, expect, it } from 'vitest'
import { entryPath, formatYear } from '../app/utils/editorial'

describe('formatYear', () => {
  it('affiche les années négatives et approximatives sans inventer de calendrier', () => {
    expect(formatYear({ value: -30, approximate: true })).toBe('vers −30')
    expect(formatYear({ value: 120, approximate: false })).toBe('120')
    expect(formatYear({ value: 0, approximate: false })).toBe('0')
  })

  it('préfère l’étiquette de l’auteur', () => {
    expect(formatYear({ value: 5, approximate: false, label: 'Fin de l’Âge clair' })).toBe(
      'Fin de l’Âge clair',
    )
    expect(formatYear({ value: 5, approximate: true, label: 'Âge clair' })).toBe(
      'Âge clair (approx.)',
    )
  })
})

describe('entryPath', () => {
  it('encode l’identifiant', () => {
    expect(entryPath('lieu-a')).toBe('/fiches/lieu-a')
  })
})
