<script setup lang="ts">
import { formatDate } from '~/utils/editorial'
import {
  toggledTimelines,
  type AdminEvent,
  type AdminStory,
  type StoryBoard,
} from '~/utils/stories'

interface EntrySummary {
  id: string
  title: string
}

const { t } = useI18n()
useSeoMeta({ title: () => t('admin.stories.title') })

const universe = await useAdminUniverse()
const base = computed(() => `/api/admin/universes/${encodeURIComponent(universe.value?.id ?? '')}`)
const { data, refresh } = await useFetch<StoryBoard>(() => `${base.value}/stories`, {
  key: 'admin-stories',
  ...adminFetchHooks,
  default: () => ({ stories: [], events: [] }),
})
const { data: entryList } = await useFetch<{ entries: EntrySummary[] }>(
  () => `${base.value}/entries`,
  { key: 'admin-stories-entries', ...adminFetchHooks, default: () => ({ entries: [] }) },
)

const busy = ref<string | null>(null)
const error = ref('')
const message = ref('')

// Formulaire : création (editing = null) ou modification d'un récit.
const editing = ref<string | null>(null)
const form = reactive({ title: '', summary: '', entryId: '' })
const deleting = ref<string | null>(null)

function edit(story: AdminStory | null) {
  editing.value = story?.id ?? null
  form.title = story?.title ?? ''
  form.summary = story?.summary ?? ''
  form.entryId = story?.entryId ?? ''
  deleting.value = null
}

async function run(key: string, action: () => Promise<unknown>, done?: string) {
  busy.value = key
  error.value = ''
  message.value = ''
  try {
    await action()
    await refresh()
    if (done) message.value = done
    return true
  } catch (e) {
    // Saisie refusée (message de l'API) ; 404 : supprimé entre-temps (liste rechargée) ; sinon réseau.
    const status = errorStatus(e)
    if (status === 404) await refresh()
    error.value =
      invalidInputMessage(e) ??
      (status === 404 ? t('admin.stories.gone') : t('admin.errors.network'))
    return false
  } finally {
    busy.value = null
  }
}

async function save() {
  const body = { title: form.title, summary: form.summary, entryId: form.entryId || null }
  const path = editing.value
    ? `${base.value}/stories/${encodeURIComponent(editing.value)}`
    : `${base.value}/stories`
  const ok = await run(
    'form',
    () => apiWrite(editing.value ? 'PUT' : 'POST', path, body),
    t('admin.stories.saved'),
  )
  if (ok) edit(null)
}

async function remove(story: AdminStory) {
  await run(
    story.id,
    () => apiWrite('DELETE', `${base.value}/stories/${encodeURIComponent(story.id)}`),
    t('admin.stories.deleted', { title: story.title }),
  )
  deleting.value = null
  if (editing.value === story.id) edit(null)
}

const publish = (story: AdminStory) =>
  run(
    story.id,
    () => apiWrite('POST', `${base.value}/stories/${encodeURIComponent(story.id)}/publish`),
    t('admin.stories.published', { title: story.title }),
  )

const toggle = (event: AdminEvent, target: 'main' | string) =>
  run(event.id, () =>
    apiWrite(
      'PUT',
      `${base.value}/events/${encodeURIComponent(event.id)}/timelines`,
      toggledTimelines(event, target),
    ),
  )
</script>

<template>
  <AdminPanel :title="t('admin.stories.title')" wide back>
    <p v-if="!universe" class="form__error" role="alert">{{ t('admin.home.noUniverse') }}</p>
    <template v-else>
      <p class="form__hint">{{ t('admin.stories.intro') }}</p>
      <p v-if="message" class="form__hint" role="status">{{ message }}</p>
      <p v-if="error" class="form__error" role="alert">{{ error }}</p>

      <ul v-if="data.stories.length" class="stories">
        <li v-for="story in data.stories" :key="story.id" class="stories__item">
          <span class="stories__title">{{ story.title }}</span>
          <span class="stories__meta">
            {{ story.id }} ·
            <span class="state" :data-state="story.state">{{
              t(`admin.stories.states.${story.state}`)
            }}</span>
          </span>
          <span class="stories__actions">
            <button
              v-if="story.state === 'MODIFIED'"
              class="button button--small"
              type="button"
              :disabled="!!busy"
              @click="publish(story)"
            >
              {{ t('admin.entries.publish') }}
            </button>
            <button
              class="button button--secondary button--small"
              type="button"
              :disabled="!!busy"
              @click="edit(story)"
            >
              {{ t('admin.stories.edit') }}
            </button>
            <button
              v-if="deleting !== story.id"
              class="button button--secondary button--small"
              type="button"
              :disabled="!!busy"
              @click="deleting = story.id"
            >
              {{ t('admin.stories.delete') }}
            </button>
            <button
              v-else
              class="button button--small"
              type="button"
              :disabled="!!busy"
              @click="remove(story)"
            >
              {{ t('admin.stories.confirmDelete') }}
            </button>
          </span>
        </li>
      </ul>
      <p v-else class="form__hint">{{ t('admin.stories.empty') }}</p>

      <form class="form story-form" @submit.prevent="save">
        <h2 class="section-title">
          {{ editing ? t('admin.stories.editTitle') : t('admin.stories.create') }}
        </h2>
        <div class="form__field">
          <label class="form__label" for="story-title">{{ t('admin.stories.fieldTitle') }}</label>
          <input
            id="story-title"
            v-model="form.title"
            class="form__input"
            required
            maxlength="300"
          />
        </div>
        <div class="form__field">
          <label class="form__label" for="story-summary">{{
            t('admin.stories.fieldSummary')
          }}</label>
          <textarea
            id="story-summary"
            v-model="form.summary"
            class="form__input"
            rows="3"
            maxlength="2000"
          />
        </div>
        <div class="form__field">
          <label class="form__label" for="story-entry">{{ t('admin.stories.fieldEntry') }}</label>
          <select id="story-entry" v-model="form.entryId" class="form__input">
            <option value="">{{ t('admin.stories.noEntry') }}</option>
            <option v-for="entry in entryList.entries" :key="entry.id" :value="entry.id">
              {{ entry.title }}
            </option>
          </select>
        </div>
        <div class="story-form__actions">
          <button class="button" type="submit" :disabled="!!busy">
            {{ editing ? t('admin.stories.save') : t('admin.stories.create') }}
          </button>
          <button v-if="editing" class="button button--secondary" type="button" @click="edit(null)">
            {{ t('admin.entries.cancel') }}
          </button>
        </div>
      </form>

      <h2 class="section-title">{{ t('admin.stories.eventsTitle') }}</h2>
      <p class="form__hint">{{ t('admin.stories.eventsHint') }}</p>
      <p v-if="!data.events.length" class="form__hint">{{ t('admin.stories.noEvents') }}</p>
      <ul class="events">
        <li v-for="event in data.events" :key="event.id" class="events__item">
          <NuxtLink class="events__title" :to="`/admin/fiches/${encodeURIComponent(event.id)}`">
            {{ event.title }}
          </NuxtLink>
          <span class="events__date">{{
            event.start ? formatDate(event.start) : t('timeline.undated')
          }}</span>
          <span v-if="!event.inMainTimeline && !event.storyIds.length" class="events__warning">
            {{ t('admin.stories.nowhere') }}
          </span>
          <span class="events__chips">
            <button
              type="button"
              class="chip"
              :aria-pressed="event.inMainTimeline"
              :disabled="!!busy"
              @click="toggle(event, 'main')"
            >
              {{ t('timeline.general') }}
            </button>
            <button
              v-for="story in data.stories"
              :key="story.id"
              type="button"
              class="chip"
              :aria-pressed="event.storyIds.includes(story.id)"
              :disabled="!!busy"
              @click="toggle(event, story.id)"
            >
              {{ story.title }}
            </button>
          </span>
        </li>
      </ul>
    </template>
  </AdminPanel>
</template>

<style scoped lang="scss">
.section-title {
  margin: var(--space-6) 0 var(--space-2);
  font-size: var(--font-size-base);
  font-weight: 500;
}

.stories,
.events {
  margin: 0;
  padding: 0;
  list-style: none;
}

.stories__item {
  display: grid;
  grid-template-columns: 1fr auto;
  gap: var(--space-1) var(--space-3);
  padding: var(--space-3) 0;
  border-bottom: var(--line-thin) solid var(--color-line);
}

.stories__title {
  font-weight: 500;
  overflow-wrap: anywhere;
}

.stories__meta {
  grid-column: 1;
  font-size: var(--font-size-sm);
  color: var(--color-ink-muted);
}

.stories__actions {
  grid-column: 2;
  grid-row: 1 / span 2;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: flex-end;
  gap: var(--space-2);
}

.story-form__actions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-3);
}

.events__item {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: var(--space-1) var(--space-3);
  padding: var(--space-3) 0;
  border-bottom: var(--line-thin) solid var(--color-line);
}

.events__title {
  color: var(--color-ink);
  font-weight: 500;
  overflow-wrap: anywhere;
}

.events__date {
  font-size: var(--font-size-sm);
  color: var(--color-ink-muted);
}

.events__warning {
  flex-basis: 100%;
  font-size: var(--font-size-sm);
  color: var(--color-accent);
}

.events__chips {
  display: flex;
  flex-basis: 100%;
  flex-wrap: wrap;
  gap: var(--space-2);
}

.chip {
  min-height: 2.5rem;
  padding: var(--space-1) var(--space-3);
  color: var(--color-ink);
  font: inherit;
  font-size: var(--font-size-sm);
  background: transparent;
  border: var(--line-thin) solid var(--color-line);
  border-radius: 999px;
  cursor: pointer;

  &[aria-pressed='true'] {
    color: var(--color-surface);
    background: var(--color-ink);
    border-color: var(--color-ink);
  }

  &:disabled {
    opacity: 0.6;
  }
}
</style>
