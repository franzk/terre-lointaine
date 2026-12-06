import { describe, expect, it } from 'vitest'
import { basicPassword, safeEqual } from '../server/utils/site-lock'

const basic = (user: string, password: string) =>
  `Basic ${Buffer.from(`${user}:${password}`).toString('base64')}`

describe('basicPassword', () => {
  it('extrait le mot de passe', () => {
    expect(basicPassword(basic('visiteur', 's3cret:avec:deux-points'))).toBe(
      's3cret:avec:deux-points',
    )
  })

  it('refuse un en-tête absent ou d’un autre schéma', () => {
    expect(basicPassword(undefined)).toBeNull()
    expect(basicPassword('Bearer abc')).toBeNull()
  })
})

describe('safeEqual', () => {
  it('compare exactement', () => {
    expect(safeEqual('abc', 'abc')).toBe(true)
    expect(safeEqual('abc', 'abd')).toBe(false)
    expect(safeEqual('abc', 'abcd')).toBe(false)
  })
})
