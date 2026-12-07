<script setup lang="ts">
import { entryPath } from '~/utils/editorial'
import { timelinePath } from '~/utils/timeline'

interface TypePage {
  id: string
  label: string
  nativeType: boolean
  entries: { id: string; title: string; excerpt: string }[]
}

const { t } = useI18n()
const route = useRoute()
const api = usePublicApi()
const typeId = computed(() => String(route.params.type))
const { data: page, error } = await useFetch<TypePage>(
  () => api(`/types/${encodeURIComponent(typeId.value)}`),
  {
    key: () => `type-${typeId.value}`,
  },
)
throwIfMissing(error)
useSeoMeta({ title: () => page.value?.label ?? '' })
</script>

<template>
  <div>
    <SiteHeader />
    <main v-if="page" class="list-page">
      <div class="list-page__head">
        <TypeEmblem class="list-page__emblem" :type-id="page.nativeType ? page.id : 'custom'" />
        <h1 class="list-page__title">{{ page.label }}</h1>
      </div>
      <NuxtLink v-if="page.id === 'event'" class="list-page__timeline" :to="timelinePath()">
        {{ t('timeline.link') }} →
      </NuxtLink>
      <p v-if="!page.entries.length" class="list-page__empty">{{ t('public.emptyList') }}</p>
      <ul v-else class="cards">
        <li v-for="entry in page.entries" :key="entry.id" class="cards__item">
          <NuxtLink class="cards__title" :to="entryPath(entry.id)">{{ entry.title }}</NuxtLink>
          <p v-if="entry.excerpt" class="cards__excerpt">{{ entry.excerpt }}</p>
        </li>
      </ul>
    </main>
  </div>
</template>

<style scoped lang="scss">
.list-page {
  max-width: var(--layout-max-width);
  margin: 0 auto;
  padding: var(--space-6) var(--space-4) var(--space-8);

  &__head {
    display: flex;
    align-items: center;
    gap: var(--space-4);
  }

  &__emblem {
    width: 6rem;
    flex: none;
  }

  &__title {
    margin: 0;
    font-size: var(--font-size-2xl);
    font-weight: 500;
  }

  &__timeline {
    display: inline-block;
    margin-top: var(--space-4);
  }

  &__empty {
    margin-top: var(--space-6);
    color: var(--color-ink-muted);
  }
}

.cards {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(min(100%, 18rem), 1fr));
  gap: var(--space-4);
  margin: var(--space-6) 0 0;
  padding: 0;
  list-style: none;

  &__item {
    padding: var(--space-4);
    background: var(--color-surface);
    border-top: 2px solid var(--color-ink);
  }

  &__title {
    color: var(--color-ink);
    font-weight: 500;
    font-size: 1.1rem;
    text-decoration: none;

    &:hover {
      text-decoration: underline;
    }
  }

  &__excerpt {
    margin: var(--space-2) 0 0;
    color: var(--color-ink-muted);
    font-size: var(--font-size-sm);
  }
}
</style>
