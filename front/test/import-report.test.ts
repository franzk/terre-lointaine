import { describe, expect, it } from 'vitest'
import { hasChanges, summaryRows, type ImportReport } from '../app/utils/import-report'

const none = { created: 0, updated: 0, unchanged: 0 }
const report = (over: Partial<ImportReport>): ImportReport => ({
  revision: 0,
  valid: true,
  applied: false,
  types: none,
  entries: none,
  trees: none,
  tracks: none,
  stories: none,
  parentages: { added: 0, existing: 0 },
  unions: { added: 0, existing: 0 },
  changes: [],
  errors: [],
  errorCount: 0,
  warnings: [],
  ...over,
})

describe('import-report', () => {
  it('ne propose pas d’importer un lot identique', () => {
    expect(hasChanges(report({ entries: { created: 0, updated: 0, unchanged: 4 } }))).toBe(false)
    expect(hasChanges(report({ parentages: { added: 1, existing: 0 } }))).toBe(true)
  })

  it('résume seulement les collections présentes', () => {
    const rows = summaryRows(
      report({
        entries: { created: 2, updated: 0, unchanged: 1 },
        unions: { added: 0, existing: 1 },
      }),
    )
    expect(rows.map((r) => r.key)).toEqual(['entries', 'unions'])
  })
})
