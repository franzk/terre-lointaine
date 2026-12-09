/** Mise en page des frises : échelle à vides compressés, pistes et sous-colonnes, formats d'unités. */
import { formatDate, yearAndDay, type ContractDate } from './editorial'

export type TimelineUnit = 'year' | 'day' | 'hour' | 'minute'

export interface TimelineEvent {
  id: string
  title: string
  excerpt: string
  start: ContractDate
  end: ContractDate | null
  trackId: string | null
  hasChildren: boolean
}

export interface Story {
  id: string
  title: string
  summary: string | null
  /** Fiche publiée du récit, ou null. */
  entryId: string | null
}

export interface Timeline {
  parentId: string | null
  /** Récit affiché (frise racine d'un récit), ou null. */
  story: Story | null
  parentTitle: string | null
  upId: string | null
  unit: TimelineUnit
  tracks: { id: string; title: string }[]
  events: TimelineEvent[]
  undated: { id: string; title: string; excerpt: string; hasChildren: boolean }[]
}

/** Écart (en pixels, avant zoom) au-delà duquel un vide est compressé et marqué « ≈ ». */
const MAX_GAP_PX = 160
/** Écart visé pour un écart typique (médiane) entre deux dates. */
const TYPICAL_GAP_PX = 64

export interface CompressedScale {
  /** Position (pixels, avant zoom) d'une valeur de l'axe. */
  at: (value: number) => number
  /** Longueur totale de l'axe. */
  length: number
  /** Dates distinctes de la frise, avec leur position. */
  stops: { value: number; pos: number }[]
  /** Milieux des vides compressés, pour y dessiner une coupure. */
  breaks: number[]
}

/**
 * Échelle linéaire par morceaux : chaque écart entre deux dates consécutives est proportionnel,
 * sauf les très longs vides, ramenés à MAX_GAP_PX. L'ordre et les durées courtes restent fidèles.
 */
export function compressedScale(values: number[]): CompressedScale {
  const sorted = [...new Set(values)].sort((a, b) => a - b)
  if (sorted.length === 0) return { at: () => 0, length: 0, stops: [], breaks: [] }
  const gaps = sorted.slice(1).map((v, i) => v - sorted[i]!)
  const typical = median(gaps) || 1
  const perUnit = TYPICAL_GAP_PX / typical
  const stops = [{ value: sorted[0]!, pos: 0 }]
  const breaks: number[] = []
  for (let i = 0; i < gaps.length; i++) {
    const previous = stops[i]!.pos
    const natural = gaps[i]! * perUnit
    const length = Math.min(natural, MAX_GAP_PX)
    if (natural > MAX_GAP_PX) breaks.push(previous + length / 2)
    stops.push({ value: sorted[i + 1]!, pos: previous + length })
  }
  const at = (value: number) => {
    let lo = 0
    let hi = stops.length - 1
    if (value <= stops[0]!.value) return 0
    if (value >= stops[hi]!.value) return stops[hi]!.pos
    while (hi - lo > 1) {
      const mid = (lo + hi) >> 1
      if (stops[mid]!.value <= value) lo = mid
      else hi = mid
    }
    const a = stops[lo]!
    const b = stops[hi]!
    return a.pos + ((value - a.value) / (b.value - a.value)) * (b.pos - a.pos)
  }
  return { at, length: stops[stops.length - 1]!.pos, stops, breaks }
}

function median(values: number[]): number {
  if (!values.length) return 0
  const s = [...values].sort((a, b) => a - b)
  const mid = s.length >> 1
  return s.length % 2 ? s[mid]! : (s[mid - 1]! + s[mid]!) / 2
}

export interface PlacedEvent {
  event: TimelineEvent
  /** Index de piste (0 = piste par défaut si elle existe). */
  lane: number
  /** Sous-colonne dans la piste, pour éviter les chevauchements. */
  column: number
  /** Positions sur l'axe du temps, zoom compris. */
  from: number
  to: number
}

export interface Lane {
  id: string | null
  title: string
  columns: number
}

/**
 * Place les événements dans leur piste ; dans une piste, répartit en sous-colonnes ceux dont
 * l'emprise (durée puis étiquette) se chevauche. labelExtent : place réservée après la fin sur l'axe.
 */
export function placeEvents(
  timeline: Timeline,
  at: (value: number) => number,
  labelExtent: (event: TimelineEvent) => number,
): { lanes: Lane[]; placed: PlacedEvent[] } {
  const known = new Set(timeline.tracks.map((t) => t.id))
  const hasDefault = timeline.events.some((e) => !e.trackId || !known.has(e.trackId))
  const lanes: Lane[] = [
    ...(hasDefault ? [{ id: null, title: '', columns: 1 }] : []),
    ...timeline.tracks.map((t) => ({ id: t.id, title: t.title, columns: 1 })),
  ]
  const laneOf = new Map(lanes.map((l, i) => [l.id, i]))
  const ordered = [...timeline.events].sort(
    (a, b) =>
      a.start.value - b.start.value ||
      a.title.localeCompare(b.title, 'fr') ||
      a.id.localeCompare(b.id),
  )
  const columnEnds: number[][] = lanes.map(() => [])
  const placed: PlacedEvent[] = []
  for (const event of ordered) {
    const lane = laneOf.get(event.trackId && known.has(event.trackId) ? event.trackId : null) ?? 0
    const from = at(event.start.value)
    const to = event.end ? at(event.end.value) : from
    // L'étiquette suit la fin de l'événement (horizontal) ou son début (vertical) : on réserve après la fin.
    const reach = to + labelExtent(event)
    const ends = columnEnds[lane]!
    let column = ends.findIndex((end) => end <= from)
    if (column < 0) column = ends.length
    ends[column] = reach
    placed.push({ event, lane, column, from, to })
  }
  lanes.forEach((l, i) => (l.columns = Math.max(1, columnEnds[i]!.length)))
  return { lanes, placed }
}

/** Valeur d'axe lisible : année (et jour) pour une frise racine, décalages (≥ 0) pour une sous-frise. */
export function formatAxisValue(value: number, unit: TimelineUnit, root: boolean): string {
  if (root) {
    const { year, day } = yearAndDay(value)
    return day === 1 ? year : `${year} · j${day}`
  }
  switch (unit) {
    case 'minute':
      return value < 60
        ? `${value} min`
        : `${Math.floor(value / 60)} h ${String(value % 60).padStart(2, '0')}`
    case 'hour':
      return `${value} h`
    case 'day':
      return `J+${value}`
    default:
      return `+${value} an${value > 1 ? 's' : ''}`
  }
}

/** Date d'un événement, même convention que les fiches (« vers », étiquette de l'auteur). */
export function formatTimelineDate(date: ContractDate, unit: TimelineUnit, root: boolean): string {
  if (root || date.label) return formatDate(date)
  const text = formatAxisValue(date.value, unit, root)
  return date.approximate ? `vers ${text}` : text
}

/** Ordre chronologique (vue liste). */
export function chronological(events: TimelineEvent[]): TimelineEvent[] {
  return [...events].sort(
    (a, b) =>
      a.start.value - b.start.value ||
      a.title.localeCompare(b.title, 'fr') ||
      a.id.localeCompare(b.id),
  )
}

/** Lien vers une frise ; storyId garde le récit choisi en descendant dans les sous-frises et en remontant. */
export const timelinePath = (eventId?: string | null, storyId?: string | null) => ({
  path: eventId ? `/chronologie/${encodeURIComponent(eventId)}` : '/chronologie',
  query: storyId ? { recit: storyId } : {},
})
