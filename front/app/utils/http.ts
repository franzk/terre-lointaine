/** Statut HTTP d'une erreur $fetch, ou 0 si le réseau a échoué. */
export function errorStatus(error: unknown): number {
  const e = error as { statusCode?: unknown; status?: unknown } | null
  const status = e?.statusCode ?? e?.status
  return typeof status === 'number' ? status : 0
}

/** Message d'une saisie refusée par l'administration (422 { message }), ou null. */
export function invalidInputMessage(error: unknown): string | null {
  const message = (error as { data?: { message?: unknown } } | null)?.data?.message
  return errorStatus(error) === 422 && typeof message === 'string' ? message : null
}
