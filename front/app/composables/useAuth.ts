import type { AuthSession } from '~/utils/admin-redirect'

/** État de connexion partagé entre le serveur (SSR) et le navigateur. */
export const useAuthSession = () => useState<AuthSession | null>('auth-session', () => null)

/**
 * Relit l'état de connexion auprès de l'API.
 * Les composables sont appelés AVANT tout await : en SSR, le contexte Nuxt est perdu ensuite.
 * useRequestFetch transmet le cookie de session lors du rendu serveur.
 */
export async function refreshAuthSession(): Promise<AuthSession> {
  const state = useAuthSession()
  const fetch = useRequestFetch()
  const session = await fetch<AuthSession>('/api/auth/session')
  state.value = session
  return session
}
