<script setup lang="ts">
import { typePath } from '~/utils/editorial'
import { timelinePath } from '~/utils/timeline'

interface TypeTile {
  id: string
  label: string
  nativeType: boolean
  count: number
}
interface Portal {
  id: string
  title: string
  types: TypeTile[]
}

const { t } = useI18n()
const api = usePublicApi()
const { data: portal, error } = await useFetch<Portal>(api(), { key: 'portal' })
throwIfMissing(error)

useSeoMeta({
  title: () => portal.value?.title ?? t('portal.title'),
  description: () => t('portal.tagline'),
})
</script>

<template>
  <main v-if="portal" class="portal">
    <h1 class="portal__title">{{ portal.title }}</h1>
    <p class="portal__tagline">{{ t('portal.tagline') }}</p>

    <ul class="tiles">
      <li v-for="type in portal.types" :key="type.id">
        <NuxtLink class="tile" :to="typePath(type.id)">
          <TypeEmblem class="tile__emblem" :type-id="type.nativeType ? type.id : 'custom'" />
          <span class="tile__label">{{ type.label }}</span>
          <span class="tile__count">
            {{ type.count ? t('portal.count', { n: type.count }, type.count) : t('portal.empty') }}
          </span>
        </NuxtLink>
      </li>
    </ul>
    <NuxtLink class="portal__timeline" :to="timelinePath()">{{ t('timeline.link') }} →</NuxtLink>
  </main>
</template>

<style scoped lang="scss">
.portal {
  max-width: var(--layout-max-width);
  margin: 0 auto;
  padding: var(--space-8) var(--space-4);

  &__title {
    margin: 0;
    font-size: var(--font-size-3xl);
    font-weight: 500;
    letter-spacing: -0.01em;
  }

  &__timeline {
    display: inline-block;
    margin-top: var(--space-6);
  }

  &__tagline {
    margin-top: var(--space-1);
    color: var(--color-ink-muted);
  }
}

.tiles {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(min(100%, 10rem), 1fr));
  gap: var(--space-4);
  margin: var(--space-8) 0 0;
  padding: 0;
  list-style: none;
}

.tile {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
  height: 100%;
  padding: var(--space-4);
  color: var(--color-ink);
  text-decoration: none;
  background: var(--color-surface);
  border: var(--line-thin) solid var(--color-line);
  border-radius: 2px;
  transition: border-color 0.15s;

  &:hover {
    border-color: var(--color-ink);
  }

  &__emblem {
    margin-bottom: var(--space-2);
  }

  &__label {
    font-size: 1.15rem;
    font-weight: 500;
  }

  &__count {
    font-size: var(--font-size-sm);
    color: var(--color-ink-muted);
  }
}
</style>
