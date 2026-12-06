import { describe, expect, it } from 'vitest'
import { relayHeaders, relayTarget } from '../server/utils/api-relay'

describe('relayHeaders', () => {
  it('retire le mot de passe du site et les en-têtes falsifiables, garde X-Real-IP', () => {
    expect(
      relayHeaders({
        authorization: 'Basic eDp5',
        'x-forwarded-host': 'evil.example',
        forwarded: 'host=evil.example',
        cookie: 'SESSION=abc',
        'x-forwarded-for': '203.0.113.7',
        'x-real-ip': '198.51.100.1',
        'content-type': 'application/json',
      }),
    ).toEqual({
      cookie: 'SESSION=abc',
      'x-real-ip': '198.51.100.1',
      'content-type': 'application/json',
    })
  })
})

describe('relayTarget', () => {
  const base = 'http://tl-api:8080'

  it('garde les routes /api/ et leur requête', () => {
    expect(relayTarget(base, '/api/public/status?a=1')).toBe(
      'http://tl-api:8080/api/public/status?a=1',
    )
  })

  it('refuse les chemins qui sortent de /api/', () => {
    expect(relayTarget(base, '/api/../actuator/env')).toBeNull()
    expect(relayTarget(base, '/api/%2e%2e/actuator/env')).toBeNull()
    expect(relayTarget(base, '/api/%2E%2E/actuator/env')).toBeNull()
  })
})
