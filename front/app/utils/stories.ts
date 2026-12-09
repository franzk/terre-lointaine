/** Récits vus de l'administration (StoryAdminController). */
import type { ContractDate, EntryState } from './editorial'

export interface AdminStory {
  id: string
  title: string
  summary: string | null
  entryId: string | null
  order: number
  /** Copie publique : absente (DRAFT), à jour (PUBLISHED) ou différente (MODIFIED). */
  state: EntryState
}

/** Événement de premier niveau et ses chronologies (version de travail). */
export interface AdminEvent {
  id: string
  title: string
  start: ContractDate | null
  inMainTimeline: boolean
  storyIds: string[]
}

export interface StoryBoard {
  stories: AdminStory[]
  events: AdminEvent[]
}

/** Bascule la présence d'un événement dans la chronologie générale ('main') ou dans un récit. */
export function toggledTimelines(
  event: AdminEvent,
  target: 'main' | string,
): { inMainTimeline: boolean; storyIds: string[] } {
  if (target === 'main') return { inMainTimeline: !event.inMainTimeline, storyIds: event.storyIds }
  return {
    inMainTimeline: event.inMainTimeline,
    storyIds: event.storyIds.includes(target)
      ? event.storyIds.filter((id) => id !== target)
      : [...event.storyIds, target],
  }
}
