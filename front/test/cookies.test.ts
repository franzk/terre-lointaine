import { describe, expect, it } from 'vitest'
import { readCookie } from '../app/utils/cookies'

describe('readCookie', () => {
  it('trouve un cookie parmi d’autres', () => {
    expect(readCookie('a=1; XSRF-TOKEN=abc%2Bdef; b=2', 'XSRF-TOKEN')).toBe('abc+def')
  })

  it('ne confond pas un nom qui en contient un autre', () => {
    expect(readCookie('MY-XSRF-TOKEN=nope', 'XSRF-TOKEN')).toBeNull()
  })

  it('renvoie null sans cookie', () => {
    expect(readCookie('', 'XSRF-TOKEN')).toBeNull()
  })
})
