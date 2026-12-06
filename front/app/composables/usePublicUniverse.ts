/** Chemin de l'API publique de l'univers affiché par le site (runtimeConfig.public.universeId). */
export function usePublicApi() {
  const { universeId } = useRuntimeConfig().public
  return (path = '') => `/api/public/universes/${encodeURIComponent(universeId)}${path}`
}

/** Page publique introuvable (non publiée ou inexistante) : vraie 404, pour les robots aussi. */
export function throwIfMissing(error: Ref<unknown>) {
  if (error.value) {
    const status = errorStatus(error.value)
    throw createError({ statusCode: status === 404 ? 404 : 503, fatal: true })
  }
}
