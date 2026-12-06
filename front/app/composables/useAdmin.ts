import { handleUnauthorized } from '~/utils/unauthorized'

export interface OwnedUniverse {
  id: string
  title: string
}

/**
 * À étaler dans chaque useFetch d'administration : un 401 (session expirée) renvoie vers la connexion,
 * côté navigateur. Les écritures passent par apiWrite, qui fait de même.
 */
export const adminFetchHooks = {
  onResponseError({ response }: { response: Response }) {
    if (import.meta.client && response.status === 401) void handleUnauthorized()
  },
}

/** Univers administré (V1 : le premier, et le seul, du propriétaire). */
export async function useAdminUniverse() {
  const { data } = await useFetch<OwnedUniverse[]>('/api/admin/universes', {
    key: 'admin-universes',
    default: () => [],
    ...adminFetchHooks,
  })
  return computed(() => data.value[0] ?? null)
}
