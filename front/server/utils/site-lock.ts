import { timingSafeEqual } from 'node:crypto'

/** Compare deux chaînes en temps constant. */
export function safeEqual(a: string, b: string): boolean {
  const bufA = Buffer.from(a)
  const bufB = Buffer.from(b)
  return bufA.length === bufB.length && timingSafeEqual(bufA, bufB)
}

/** Extrait le mot de passe d'un en-tête Authorization Basic, ou null. */
export function basicPassword(header: string | undefined): string | null {
  if (!header?.startsWith('Basic ')) return null
  const decoded = Buffer.from(header.slice(6), 'base64').toString('utf8')
  const separator = decoded.indexOf(':')
  return separator === -1 ? null : decoded.slice(separator + 1)
}
