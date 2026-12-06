/** Types et mise en forme partagés par l'administration et le site public. */

export type EntryState = 'DRAFT' | 'PUBLISHED' | 'MODIFIED'

export interface ContractDate {
  value: number
  approximate: boolean
  label?: string
}

/** Année signée du contrat, avec le signe moins typographique et « vers » si elle est approximative. */
export function formatYear(date: ContractDate): string {
  if (date.label) return date.approximate ? `${date.label} (approx.)` : date.label
  const year = date.value < 0 ? `−${Math.abs(date.value)}` : `${date.value}`
  return date.approximate ? `vers ${year}` : year
}

/** Lien public d'une fiche et d'une rubrique. */
export const entryPath = (id: string) => `/fiches/${encodeURIComponent(id)}`
export const typePath = (id: string) => `/rubriques/${encodeURIComponent(id)}`
