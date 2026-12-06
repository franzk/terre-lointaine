export interface AuthSession {
  authenticated: boolean
  username: string | null
  setupAvailable: boolean
}

export const ADMIN_HOME = '/admin'
export const ADMIN_LOGIN = '/admin/connexion'
export const ADMIN_SETUP = '/admin/installation'

/**
 * Où envoyer le visiteur d'une page /admin selon son état de connexion, ou null pour rester.
 * Confort d'affichage seulement : l'API vérifie elle-même chaque accès.
 */
export function adminRedirect(session: AuthSession, path: string): string | null {
  const normalized = path.replace(/\/+$/, '') || '/'
  if (session.authenticated) {
    return normalized === ADMIN_LOGIN || normalized === ADMIN_SETUP ? ADMIN_HOME : null
  }
  const entry = session.setupAvailable ? ADMIN_SETUP : ADMIN_LOGIN
  return normalized === entry ? null : entry
}

export function isAdminPath(path: string): boolean {
  return path === ADMIN_HOME || path.startsWith(`${ADMIN_HOME}/`)
}
