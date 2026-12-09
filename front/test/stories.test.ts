import { describe, expect, it } from 'vitest'
import { toggledTimelines, type AdminEvent } from '../app/utils/stories'

const event: AdminEvent = {
  id: 'a',
  title: 'A',
  start: null,
  inMainTimeline: true,
  storyIds: ['s'],
}

describe('toggledTimelines', () => {
  it('bascule la chronologie générale sans toucher aux récits', () => {
    expect(toggledTimelines(event, 'main')).toEqual({ inMainTimeline: false, storyIds: ['s'] })
  })

  it('ajoute ou retire un récit', () => {
    expect(toggledTimelines(event, 't')).toEqual({ inMainTimeline: true, storyIds: ['s', 't'] })
    expect(toggledTimelines(event, 's')).toEqual({ inMainTimeline: true, storyIds: [] })
  })
})
