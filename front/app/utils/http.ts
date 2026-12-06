/** Statut HTTP d'une erreur $fetch, ou 0 si le réseau a échoué. */
export function errorStatus(error: unknown): number {
  const e = error as { statusCode?: unknown; status?: unknown } | null
  const status = e?.statusCode ?? e?.status
  return typeof status === 'number' ? status : 0
}
