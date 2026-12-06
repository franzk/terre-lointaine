import { errorStatus } from '~/utils/http'
import { handleUnauthorized } from '~/utils/unauthorized'

export interface OwnedUniverse {
  id: string
  title: string
}

/** À appeler après chaque lecture d'administration (useFetch) : un 401 renvoie vers la connexion. */
export function redirectOnUnauthorized(error: Ref<unknown>) {
  watch(
    error,
    async (value) => {
      if (value && errorStatus(value) === 401) await handleUnauthorized()
    },
    { immediate: true },
  )
}

/** Univers administré (V1 : le premier, et le seul, du propriétaire). */
export async function useAdminUniverse() {
  const { data, error } = await useFetch<OwnedUniverse[]>('/api/admin/universes', {
    key: 'admin-universes',
    default: () => [],
  })
  redirectOnUnauthorized(error)
  return computed(() => data.value?.[0] ?? null)
}
