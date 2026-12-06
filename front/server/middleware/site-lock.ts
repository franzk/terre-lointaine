/**
 * Site caché jusqu'au feu vert du propriétaire.
 * Tant que siteLocked vaut true, tout le site (pages, API publique, médias via le front)
 * demande un mot de passe global et n'est pas indexable.
 */
export default defineEventHandler((event) => {
  const { siteLocked, sitePassword } = useRuntimeConfig(event)
  if (!siteLocked) return

  setResponseHeader(event, 'X-Robots-Tag', 'noindex, nofollow')

  if (!sitePassword) {
    throw createError({
      statusCode: 503,
      statusMessage: 'Site verrouillé sans mot de passe configuré',
    })
  }

  const password = basicPassword(getRequestHeader(event, 'authorization'))
  if (password !== null && safeEqual(password, sitePassword)) return

  setResponseHeader(event, 'WWW-Authenticate', 'Basic realm="Terre Lointaine", charset="UTF-8"')
  throw createError({ statusCode: 401, statusMessage: 'Authentification requise' })
})
