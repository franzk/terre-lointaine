/** Rapport d'aperçu ou d'import renvoyé par l'API (ImportReport). */
export interface ImportIssue {
  path: string | null
  objectId: string | null
  message: string
}

export interface Counts {
  created: number
  updated: number
  unchanged: number
}

export interface RelationCounts {
  added: number
  existing: number
}

export interface ImportReport {
  revision: number
  valid: boolean
  applied: boolean
  types: Counts
  entries: Counts
  trees: Counts
  tracks: Counts
  stories: Counts
  parentages: RelationCounts
  unions: RelationCounts
  changes: { collection: string; id: string; title: string; kind: 'CREATED' | 'UPDATED' }[]
  errors: ImportIssue[]
  errorCount: number
  warnings: ImportIssue[]
}

/** Vrai si le lot changerait quelque chose (sinon, pas de bouton « Importer »). */
export function hasChanges(report: ImportReport): boolean {
  return report.changes.length > 0 || report.parentages.added > 0 || report.unions.added > 0
}

/** Lignes du résumé, sans les collections absentes du lot. */
export function summaryRows(
  report: ImportReport,
): { key: string; counts: Counts | RelationCounts }[] {
  const rows: { key: string; counts: Counts | RelationCounts }[] = []
  for (const key of ['entries', 'types', 'trees', 'tracks', 'stories'] as const) {
    const c = report[key]
    if (c.created + c.updated + c.unchanged > 0) rows.push({ key, counts: c })
  }
  for (const key of ['parentages', 'unions'] as const) {
    const c = report[key]
    if (c.added + c.existing > 0) rows.push({ key, counts: c })
  }
  return rows
}
