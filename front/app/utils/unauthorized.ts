import { ADMIN_LOGIN } from './admin-redirect'

/**
 * Seul point de traitement d'un 401 côté front (session expirée) : retour à la connexion.
 * Les pages gardent leur état local (lot d'import choisi…) tant qu'elles ne sont pas rechargées.
 */
export async function handleUnauthorized(): Promise<void> {
  const session = useAuthSession()
  session.value = null
  await navigateTo(ADMIN_LOGIN)
}
