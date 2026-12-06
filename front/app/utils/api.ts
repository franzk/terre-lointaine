import { readCookie } from './cookies'
import { errorStatus } from './http'
import { handleUnauthorized } from './unauthorized'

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
 * Un 401 sur /api/admin/** (session expirée) renvoie vers la connexion (handleUnauthorized), puis
 * l'erreur remonte. Sur /api/auth/**, un 401 veut dire « identifiants ou jeton faux » : la page l'affiche.
 * Un corps texte est envoyé tel quel en JSON (fichier d'import, validé par l'API).
 * Les lectures passent par useFetch / $fetch directement.
 */
export async function apiWrite<T>(
  method: Method,
  path: string,
  body?: Record<string, unknown> | FormData | string,
): Promise<T> {
  const send = async (refresh: boolean) => {
    const token = await csrfToken(refresh)
    const headers: Record<string, string> = token ? { 'X-XSRF-TOKEN': token } : {}
    if (typeof body === 'string') headers['Content-Type'] = 'application/json'
    return $fetch<T>(path, { method, body, headers })
  }
  try {
    try {
      return await send(false)
    } catch (error) {
      if (errorStatus(error) !== 403) throw error
      return await send(true)
    }
  } catch (error) {
    if (errorStatus(error) === 401 && path.startsWith('/api/admin/')) await handleUnauthorized()
    throw error
  }
}
