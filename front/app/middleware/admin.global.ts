/**
 * Garde de toutes les pages /admin (globale : une future page ne peut pas l'oublier).
 * Confort d'affichage seulement : l'API vérifie elle-même chaque accès (/api/admin/**).
 */
export default defineNuxtRouteMiddleware(async (to) => {
  if (!isAdminPath(to.path)) return
  let session
  try {
    session = await refreshAuthSession()
  } catch {
    throw createError({ statusCode: 503, statusMessage: 'Service indisponible', fatal: true })
  }
  const target = adminRedirect(session, to.path)
  if (target) return navigateTo(target)
})
