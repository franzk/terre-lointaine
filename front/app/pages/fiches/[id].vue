<script setup lang="ts">
import { entryPath, formatDate, typePath, type ContractDate } from '~/utils/editorial'
import { timelinePath } from '~/utils/timeline'

interface EntryPage {
  id: string
  typeId: string
  typeLabel: string
  title: string
  html: string
  facts: Partial<Record<'birth' | 'death' | 'start' | 'end', ContractDate>>
  timeline: { parentId: string | null; storyId: string | null } | null
  backlinks: { id: string; title: string; typeLabel: string }[]
}

const { t } = useI18n()
const route = useRoute()
const api = usePublicApi()
const id = computed(() => String(route.params.id))
const { data: entry, error } = await useFetch<EntryPage>(
  () => api(`/entries/${encodeURIComponent(id.value)}`),
  {
    key: () => `entry-${id.value}`,
  },
)
throwIfMissing(error)
useSeoMeta({ title: () => entry.value?.title ?? '' })

const facts = computed(() =>
  (['birth', 'death', 'start', 'end'] as const)
    .filter((key) => entry.value?.facts[key])
    .map((key) => ({
      key,
      label: t(`public.facts.${key}`),
      value: formatDate(entry.value!.facts[key]!),
    })),
)

const timelineLink = computed(() => {
  const place = entry.value?.timeline
  if (!place) return null
  const link = timelinePath(place.parentId, place.storyId)
  return { ...link, query: { ...link.query, e: entry.value!.id } }
})
</script>

<template>
  <div>
    <SiteHeader />
    <main v-if="entry" class="entry">
      <NuxtLink class="entry__back" :to="typePath(entry.typeId)">
        ← {{ t('public.backTo', { label: entry.typeLabel }) }}
      </NuxtLink>
      <h1 class="entry__title">{{ entry.title }}</h1>

      <dl v-if="facts.length" class="facts">
        <div v-for="fact in facts" :key="fact.key" class="facts__item">
          <dt>{{ fact.label }}</dt>
          <dd>{{ fact.value }}</dd>
        </div>
      </dl>

      <NuxtLink v-if="timelineLink" class="entry__timeline" :to="timelineLink">
        {{ t('timeline.link') }} →
      </NuxtLink>

      <!-- HTML produit et assaini par l'API (liste blanche OWASP). -->
      <!-- eslint-disable-next-line vue/no-v-html -->
      <article class="rich-text" v-html="entry.html" />

      <aside v-if="entry.backlinks.length" class="backlinks">
        <h2 class="backlinks__title">{{ t('public.citedIn') }}</h2>
        <ul>
          <li v-for="link in entry.backlinks" :key="link.id">
            <NuxtLink :to="entryPath(link.id)">{{ link.title }}</NuxtLink>
            <span class="backlinks__type">{{ link.typeLabel }}</span>
          </li>
        </ul>
      </aside>
    </main>
  </div>
</template>

<style scoped lang="scss">
.entry {
  max-width: 44rem;
  margin: 0 auto;
  padding: var(--space-6) var(--space-4) var(--space-8);

  &__timeline {
    display: inline-block;
    margin-bottom: var(--space-4);
    font-size: var(--font-size-sm);
  }

  &__back {
    color: var(--color-ink-muted);
    font-size: var(--font-size-sm);
  }

  &__title {
    margin: var(--space-4) 0 var(--space-4);
    font-size: var(--font-size-3xl);
    font-weight: 500;
    line-height: 1.2;
    overflow-wrap: anywhere;
  }
}

.facts {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-4) var(--space-8);
  margin: 0 0 var(--space-6);
  padding: var(--space-3) 0;
  border-top: var(--line-thin) solid var(--color-line);
  border-bottom: var(--line-thin) solid var(--color-line);

  dt {
    font-size: var(--font-size-sm);
    color: var(--color-ink-muted);
  }

  dd {
    margin: 0;
  }
}

.backlinks {
  margin-top: var(--space-8);
  padding-top: var(--space-4);
  border-top: var(--line-thin) solid var(--color-line);

  &__title {
    margin: 0 0 var(--space-2);
    font-size: var(--font-size-base);
    font-weight: 500;
  }

  ul {
    margin: 0;
    padding: 0;
    list-style: none;
    display: flex;
    flex-direction: column;
    gap: var(--space-2);
  }

  a {
    color: var(--color-ink);
  }

  &__type {
    margin-left: var(--space-2);
    font-size: var(--font-size-sm);
    color: var(--color-ink-muted);
  }
}
</style>
