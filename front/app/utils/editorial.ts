/** Types et mise en forme partagés par l'administration et le site public. */

export type EntryState = 'DRAFT' | 'PUBLISHED' | 'MODIFIED'

/** Date du contrat. Absolue : jours entiers (année de 365 jours) ; precision « year » = à l'année près. */
export interface ContractDate {
  value: number
  approximate: boolean
  label?: string
  precision?: 'year' | 'day'
}

export const DAYS_PER_YEAR = 365

/** Année signée (signe moins typographique) et jour de l'année (1 à 365) d'une date absolue. */
export function yearAndDay(days: number): { year: string; day: number } {
  const year = Math.floor(days / DAYS_PER_YEAR)
  return {
    year: year < 0 ? `−${Math.abs(year)}` : `${year}`,
    day: days - year * DAYS_PER_YEAR + 1,
  }
}

/** Date absolue lisible : « an 120 » ou « an 120, jour 45 », « vers » si approximative. */
export function formatDate(date: ContractDate): string {
  if (date.label) return date.approximate ? `${date.label} (approx.)` : date.label
  const { year, day } = yearAndDay(date.value)
  const text = date.precision === 'year' ? `an ${year}` : `an ${year}, jour ${day}`
  return date.approximate ? `vers l'${text}` : text
}

/** Lien public d'une fiche et d'une rubrique. */
export const entryPath = (id: string) => `/fiches/${encodeURIComponent(id)}`
export const typePath = (id: string) => `/rubriques/${encodeURIComponent(id)}`
