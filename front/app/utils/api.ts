import { readCookie } from './cookies'
import { errorStatus } from './http'

type Method = 'POST' | 'PUT' | 'PATCH' | 'DELETE'

async function csrfToken(refresh: boolean): Promise<string | null> {
  let token = refresh ? null : readCookie(document.cookie, 'XSRF-TOKEN')
  if (!token) {
    // Seul GET /api/auth/session émet le cookie XSRF-TOKEN.
    await $fetch('/api/auth/session')
    token = readCookie(document.cookie, 'XSRF-TOKEN')
  }
  return token
}

/**
 * Écriture vers l'API depuis le navigateur (/api/auth/**, /api/admin/**), avec le jeton CSRF.
 * Un 403 signifie un jeton absent ou périmé : on en redemande un et on réessaie une fois.
 * Les lectures passent par useFetch / $fetch directement.
 */
export async function apiWrite<T>(
  method: Method,
  path: string,
  body?: Record<string, unknown> | FormData,
): Promise<T> {
  const send = async (refresh: boolean) => {
    const token = await csrfToken(refresh)
    return $fetch<T>(path, {
      method,
      body,
      headers: token ? { 'X-XSRF-TOKEN': token } : {},
    })
  }
  try {
    return await send(false)
  } catch (error) {
    if (errorStatus(error) !== 403) throw error
    return await send(true)
  }
}
