<script setup lang="ts">
import { entryPath } from '~/utils/editorial'
import {
  chronological,
  formatTimelineDate,
  timelinePath,
  type Story,
  type Timeline,
} from '~/utils/timeline'

const { t } = useI18n()
const route = useRoute()
const router = useRouter()
const api = usePublicApi()
const parentId = computed(() => (route.params.id ? String(route.params.id) : null))
// Récit choisi : ?recit= dans l'URL du site (en français, comme ?vue= et ?e=), ?story= côté API.
// Frise racine du récit, et contexte gardé dans les sous-frises pour y remonter.
const storyId = computed(() => (typeof route.query.recit === 'string' ? route.query.recit : null))
// Une sous-frise ne dépend pas du récit : même cache quel que soit ?recit=.
const timelineKey = () =>
  parentId.value ? `timeline-sub-${parentId.value}` : `timeline-root-${storyId.value ?? ''}`
const { data: timeline, error } = await useFetch<Timeline>(
  () =>
    api(
      parentId.value
        ? `/timeline/${encodeURIComponent(parentId.value)}`
        : storyId.value
          ? `/timeline?story=${encodeURIComponent(storyId.value)}`
          : '/timeline',
    ),
  { key: timelineKey },
)
throwIfMissing(error)
const { data: stories } = await useFetch<Story[]>(api('/stories'), {
  key: 'timeline-stories',
  default: () => [],
})
const storyTitle = computed(() => stories.value.find((s) => s.id === storyId.value)?.title ?? null)
useSeoMeta({
  title: () =>
    timeline.value?.parentTitle
      ? t('timeline.subTitle', { title: timeline.value.parentTitle })
      : timeline.value?.story
        ? t('timeline.storyTitle', { title: timeline.value.story.title })
        : t('timeline.title'),
})

// Vue et sélection dans l'URL : le retour depuis une fiche retrouve le même état.
const listView = computed(() => route.query.vue === 'liste')
const selectedId = computed(() => (typeof route.query.e === 'string' ? route.query.e : null))
function setQuery(patch: Record<string, string | undefined>) {
  router.replace({ query: { ...route.query, ...patch } })
}
const select = (id: string) => setQuery({ e: id === selectedId.value ? undefined : id })

const root = computed(() => timeline.value?.parentId === null)
const unit = computed(() => timeline.value?.unit ?? 'year')
const trackTitle = (id: string | null) =>
  timeline.value?.tracks.find((tr) => tr.id === id)?.title ?? ''
const selected = computed(
  () => timeline.value?.events.find((e) => e.id === selectedId.value) ?? null,
)
const ordered = computed(() => chronological(timeline.value?.events ?? []))
const dateText = (e: Timeline['events'][number]) => {
  const start = formatTimelineDate(e.start, unit.value, root.value)
  return e.end && e.end.value !== e.start.value
    ? `${start} → ${formatTimelineDate(e.end, unit.value, root.value)}`
    : start
}

// Sens : vertical sur mobile, horizontal sur grand écran (décision de Franz).
const horizontal = ref(false)
const chart = ref<{ zoomBy: (f: number) => void; reset: () => void } | null>(null)
let media: MediaQueryList | null = null
const onMedia = () => (horizontal.value = !!media?.matches)
onMounted(() => {
  media = window.matchMedia('(min-width: 48rem)')
  onMedia()
  media.addEventListener('change', onMedia)
})
onBeforeUnmount(() => media?.removeEventListener('change', onMedia))
</script>

<template>
  <div>
    <SiteHeader />
    <main v-if="timeline" class="timeline">
      <NuxtLink v-if="!root" class="timeline__back" :to="timelinePath(timeline.upId, storyId)">
        ←
        {{
          storyTitle && !timeline.upId
            ? t('timeline.upTo', { title: storyTitle })
            : t('timeline.up')
        }}
      </NuxtLink>
      <nav v-if="root && stories.length" class="stories" :aria-label="t('timeline.storiesLabel')">
        <NuxtLink
          class="stories__item"
          :class="{ 'stories__item--current': !timeline.story }"
          :aria-current="!timeline.story ? 'page' : undefined"
          :to="timelinePath()"
        >
          {{ t('timeline.general') }}
        </NuxtLink>
        <NuxtLink
          v-for="s in stories"
          :key="s.id"
          class="stories__item"
          :class="{ 'stories__item--current': timeline.story?.id === s.id }"
          :aria-current="timeline.story?.id === s.id ? 'page' : undefined"
          :to="timelinePath(null, s.id)"
        >
          {{ s.title }}
        </NuxtLink>
      </nav>
      <div class="timeline__head">
        <h1 class="timeline__title">
          {{
            !root
              ? t('timeline.subTitle', { title: timeline.parentTitle })
              : timeline.story
                ? timeline.story.title
                : t('timeline.title')
          }}
        </h1>
        <button
          v-if="timeline.events.length"
          type="button"
          class="timeline__toggle"
          @click="setQuery({ vue: listView ? undefined : 'liste' })"
        >
          {{ listView ? t('timeline.showChart') : t('timeline.showList') }}
        </button>
      </div>
      <p v-if="timeline.story?.summary" class="timeline__summary">{{ timeline.story.summary }}</p>
      <p v-if="timeline.story?.entryId" class="timeline__summary">
        <NuxtLink :to="entryPath(timeline.story.entryId)"
          >{{ t('timeline.storyEntry') }} →</NuxtLink
        >
      </p>
      <p class="timeline__hint">
        {{
          root
            ? t('timeline.rootHint')
            : t(`timeline.unitHint.${timeline.unit}`, { title: timeline.parentTitle })
        }}
      </p>

      <p v-if="!timeline.events.length && !timeline.undated.length" class="timeline__empty">
        {{ t('timeline.empty') }}
      </p>

      <ClientOnly v-else-if="timeline.events.length && !listView">
        <div class="timeline__stage" :class="{ 'timeline__stage--horizontal': horizontal }">
          <TimelineChart
            ref="chart"
            :timeline="timeline"
            :horizontal="horizontal"
            :selected-id="selectedId"
            :storage-key="`tl-frise-${timeline.parentId ?? ''}-${timeline.story?.id ?? ''}-${horizontal ? 'h' : 'v'}`"
            @select="select"
          />
          <div class="timeline__zoom">
            <button type="button" :aria-label="t('timeline.zoomIn')" @click="chart?.zoomBy(1.6)">
              +
            </button>
            <button
              type="button"
              :aria-label="t('timeline.zoomOut')"
              @click="chart?.zoomBy(1 / 1.6)"
            >
              −
            </button>
            <button type="button" :aria-label="t('timeline.zoomReset')" @click="chart?.reset()">
              ⟲
            </button>
          </div>
        </div>
        <template #fallback>
          <div class="timeline__stage" />
        </template>
      </ClientOnly>

      <ol v-if="listView && timeline.events.length" class="list">
        <li
          v-for="e in ordered"
          :key="e.id"
          class="list__item"
          :class="{ 'list__item--selected': e.id === selectedId }"
        >
          <span class="list__date">{{ dateText(e) }}</span>
          <NuxtLink class="list__title" :to="entryPath(e.id)">{{ e.title }}</NuxtLink>
          <span v-if="trackTitle(e.trackId)" class="list__track">{{ trackTitle(e.trackId) }}</span>
          <NuxtLink v-if="e.hasChildren" class="list__sub" :to="timelinePath(e.id, storyId)">{{
            t('timeline.openSub')
          }}</NuxtLink>
        </li>
      </ol>

      <aside v-if="selected && !listView" class="preview" aria-live="polite">
        <button
          type="button"
          class="preview__close"
          :aria-label="t('timeline.close')"
          @click="select(selected.id)"
        >
          ×
        </button>
        <p class="preview__date">
          {{ dateText(selected) }}
          <span v-if="trackTitle(selected.trackId)"> · {{ trackTitle(selected.trackId) }}</span>
        </p>
        <h2 class="preview__title">{{ selected.title }}</h2>
        <p v-if="selected.excerpt" class="preview__excerpt">{{ selected.excerpt }}</p>
        <div class="preview__actions">
          <NuxtLink :to="entryPath(selected.id)">{{ t('timeline.readEntry') }}</NuxtLink>
          <NuxtLink v-if="selected.hasChildren" :to="timelinePath(selected.id, storyId)">{{
            t('timeline.openSub')
          }}</NuxtLink>
        </div>
      </aside>

      <section v-if="timeline.undated.length" class="undated">
        <h2 class="undated__title">{{ t('timeline.undated') }}</h2>
        <ul>
          <li v-for="e in timeline.undated" :key="e.id">
            <NuxtLink :to="entryPath(e.id)">{{ e.title }}</NuxtLink>
            <NuxtLink v-if="e.hasChildren" class="list__sub" :to="timelinePath(e.id, storyId)">{{
              t('timeline.openSub')
            }}</NuxtLink>
          </li>
        </ul>
      </section>
    </main>
  </div>
</template>

<style scoped lang="scss">
.stories {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
  margin-bottom: var(--space-3);

  &__item {
    padding: var(--space-1) var(--space-3);
    color: var(--color-ink);
    font-size: var(--font-size-sm);
    text-decoration: none;
    border: var(--line-thin) solid var(--color-line);
    border-radius: 999px;

    &--current {
      color: var(--color-surface);
      background: var(--color-ink);
      border-color: var(--color-ink);
    }
  }
}

.timeline {
  max-width: var(--layout-max-width);
  margin: 0 auto;
  padding: var(--space-4) var(--space-4) var(--space-8);

  &__back {
    color: var(--color-ink-muted);
    font-size: var(--font-size-sm);
  }

  &__summary {
    margin: var(--space-2) 0 0;
    max-width: 40rem;
  }

  &__head {
    display: flex;
    flex-wrap: wrap;
    align-items: baseline;
    justify-content: space-between;
    gap: var(--space-2) var(--space-4);
    margin-top: var(--space-2);
  }

  &__title {
    margin: 0;
    font-size: var(--font-size-2xl);
    font-weight: 500;
  }

  &__toggle,
  &__zoom button,
  .preview__close {
    border: var(--line-thin) solid var(--color-line);
    border-radius: 999px;
    background: var(--color-surface);
    color: var(--color-ink);
    font: inherit;
    font-size: var(--font-size-sm);
    padding: var(--space-1) var(--space-3);
    cursor: pointer;
  }

  &__hint,
  &__empty {
    margin: var(--space-2) 0 var(--space-4);
    color: var(--color-ink-muted);
    font-size: var(--font-size-sm);
  }

  &__stage {
    position: relative;
    height: calc(100dvh - 12rem);
    min-height: 20rem;
    border: var(--line-thin) solid var(--color-line);
    border-radius: 0.5rem;
    overflow: hidden;

    &--horizontal {
      height: min(70dvh, 36rem);
    }
  }

  &__zoom {
    position: absolute;
    right: var(--space-2);
    bottom: var(--space-2);
    display: flex;
    flex-direction: column;
    gap: var(--space-1);

    button {
      width: 2.5rem;
      height: 2.5rem;
      padding: 0;
      font-size: 1.1rem;
    }
  }
}

.preview {
  position: fixed;
  left: var(--space-2);
  right: var(--space-2);
  bottom: var(--space-2);
  z-index: 10;
  max-width: 28rem;
  margin: 0 auto;
  padding: var(--space-4);
  border: var(--line-thin) solid var(--color-line);
  border-radius: 0.75rem;
  background: var(--color-surface);
  box-shadow: 0 0.5rem 2rem rgb(0 0 0 / 15%);

  &__close {
    float: right;
    padding: 0 var(--space-2) !important;
  }

  &__date {
    margin: 0;
    color: var(--color-ink-muted);
    font-size: var(--font-size-sm);
  }

  &__title {
    margin: var(--space-1) 0 0;
    font-size: 1.15rem;
    font-weight: 500;
  }

  &__excerpt {
    margin: var(--space-2) 0 0;
    font-size: var(--font-size-sm);
  }

  &__actions {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-4);
    margin-top: var(--space-3);
  }
}

.list {
  margin: 0;
  padding: 0;
  list-style: none;

  &__item {
    display: grid;
    grid-template-columns: minmax(5rem, auto) 1fr;
    gap: 0 var(--space-3);
    padding: var(--space-2) 0;
    border-bottom: var(--line-thin) solid var(--color-line);

    &--selected {
      background: var(--color-ground);
    }
  }

  &__date {
    grid-row: span 3;
    color: var(--color-ink-muted);
    font-size: var(--font-size-sm);
    font-variant-numeric: tabular-nums;
  }

  &__track,
  &__sub {
    font-size: var(--font-size-sm);
    color: var(--color-ink-muted);
  }

  &__sub {
    margin-left: var(--space-3);
  }
}

.undated {
  margin-top: var(--space-6);

  &__title {
    font-size: 1.1rem;
    font-weight: 500;
  }
}
</style>
