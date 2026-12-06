<script setup lang="ts">
import type { EntryState } from '~/utils/editorial'

interface TypeSummary {
  id: string
  label: string
  nativeType: boolean
}
interface EntrySummary {
  id: string
  typeId: string
  title: string
  state: EntryState
}
interface EntryList {
  types: TypeSummary[]
  entries: EntrySummary[]
}

const { t } = useI18n()
useSeoMeta({ title: () => t('admin.entries.title') })

const universe = await useAdminUniverse()
const base = computed(() => `/api/admin/universes/${encodeURIComponent(universe.value?.id ?? '')}`)
const { data, refresh } = await useFetch<EntryList>(() => `${base.value}/entries`, {
  key: 'admin-entries',
  ...adminFetchHooks,
  default: () => ({ types: [], entries: [] }),
})

const typeFilter = ref('')
const stateFilter = ref<'' | EntryState>('')
const busy = ref<string | null>(null)
const confirming = ref(false)
const message = ref('')
const error = ref('')

const typeLabels = computed(() => new Map(data.value.types.map((type) => [type.id, type.label])))
const shown = computed(() =>
  data.value.entries.filter(
    (e) =>
      (!typeFilter.value || e.typeId === typeFilter.value) &&
      (!stateFilter.value || e.state === stateFilter.value),
  ),
)
const pendingCount = computed(
  () => data.value.entries.filter((e) => e.state !== 'PUBLISHED').length,
)
const states: EntryState[] = ['DRAFT', 'MODIFIED', 'PUBLISHED']

async function run(key: string, action: () => Promise<unknown>) {
  busy.value = key
  error.value = ''
  message.value = ''
  try {
    await action()
    await refresh()
  } catch {
    error.value = t('admin.errors.network')
  } finally {
    busy.value = null
  }
}

const publish = (entry: EntrySummary) =>
  run(entry.id, () =>
    apiWrite('POST', `${base.value}/entries/${encodeURIComponent(entry.id)}/publish`),
  )
const unpublish = (entry: EntrySummary) =>
  run(entry.id, () =>
    apiWrite('POST', `${base.value}/entries/${encodeURIComponent(entry.id)}/unpublish`),
  )

async function publishAll() {
  confirming.value = false
  await run('*', async () => {
    const result = await apiWrite<{ published: number }>('POST', `${base.value}/publish-all`)
    message.value = t('admin.entries.publishedCount', { n: result.published })
  })
}
</script>

<template>
  <AdminPanel :title="t('admin.entries.title')" wide back>
    <p v-if="!universe" class="form__error" role="alert">{{ t('admin.home.noUniverse') }}</p>
    <p v-else-if="!data.entries.length" class="form__hint">
      {{ t('admin.entries.empty') }}
      <NuxtLink to="/admin/import">{{ t('admin.home.import') }}</NuxtLink>
    </p>

    <template v-else>
      <div class="toolbar">
        <div class="form__field">
          <label class="form__label" for="filter-type">{{ t('admin.entries.filterType') }}</label>
          <select id="filter-type" v-model="typeFilter" class="form__input">
            <option value="">{{ t('admin.entries.all') }}</option>
            <option v-for="type in data.types" :key="type.id" :value="type.id">
              {{ type.label }}
            </option>
          </select>
        </div>
        <div class="form__field">
          <label class="form__label" for="filter-state">{{ t('admin.entries.filterState') }}</label>
          <select id="filter-state" v-model="stateFilter" class="form__input">
            <option value="">{{ t('admin.entries.all') }}</option>
            <option v-for="state in states" :key="state" :value="state">
              {{ t(`admin.states.${state}`) }}
            </option>
          </select>
        </div>
      </div>

      <div v-if="pendingCount > 0" class="publish-all">
        <button
          v-if="!confirming"
          class="button"
          type="button"
          :disabled="!!busy"
          @click="confirming = true"
        >
          {{ t('admin.entries.publishAll', { n: pendingCount }) }}
        </button>
        <template v-else>
          <button class="button" type="button" :disabled="!!busy" @click="publishAll">
            {{ t('admin.entries.confirmPublishAll', { n: pendingCount }) }}
          </button>
          <button class="button button--secondary" type="button" @click="confirming = false">
            {{ t('admin.entries.cancel') }}
          </button>
        </template>
      </div>

      <p v-if="message" class="form__hint" role="status">{{ message }}</p>
      <p v-if="error" class="form__error" role="alert">{{ error }}</p>
      <p class="form__hint">{{ t('admin.entries.shown', { n: shown.length }) }}</p>

      <ul class="entries">
        <li v-for="entry in shown" :key="entry.id" class="entries__item">
          <NuxtLink class="entries__title" :to="`/admin/fiches/${encodeURIComponent(entry.id)}`">
            {{ entry.title }}
          </NuxtLink>
          <span class="entries__meta">
            {{ typeLabels.get(entry.typeId) }} ·
            <span class="state" :data-state="entry.state">{{
              t(`admin.states.${entry.state}`)
            }}</span>
          </span>
          <span class="entries__actions">
            <button
              v-if="entry.state !== 'PUBLISHED'"
              class="button button--small"
              type="button"
              :disabled="!!busy"
              @click="publish(entry)"
            >
              {{ t('admin.entries.publish') }}
            </button>
            <button
              v-if="entry.state !== 'DRAFT'"
              class="button button--secondary button--small"
              type="button"
              :disabled="!!busy"
              @click="unpublish(entry)"
            >
              {{ t('admin.entries.unpublish') }}
            </button>
          </span>
        </li>
      </ul>
    </template>
  </AdminPanel>
</template>

<style scoped lang="scss">
.toolbar {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(10rem, 1fr));
  gap: var(--space-3);
  margin-bottom: var(--space-4);
}

.publish-all {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-3);
  margin-bottom: var(--space-4);
}

.entries {
  margin: 0;
  padding: 0;
  list-style: none;

  &__item {
    display: grid;
    grid-template-columns: 1fr auto;
    gap: var(--space-1) var(--space-3);
    padding: var(--space-3) 0;
    border-bottom: var(--line-thin) solid var(--color-line);
  }

  &__title {
    color: var(--color-ink);
    font-weight: 500;
    overflow-wrap: anywhere;
  }

  &__meta {
    grid-column: 1;
    font-size: var(--font-size-sm);
    color: var(--color-ink-muted);
  }

  &__actions {
    grid-column: 2;
    grid-row: 1 / span 2;
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: flex-end;
    gap: var(--space-2);
  }
}

.state[data-state='DRAFT'] {
  color: var(--color-ink-muted);
}

.state[data-state='MODIFIED'] {
  color: var(--color-accent);
  font-weight: 500;
}

.button--small {
  min-height: 2.5rem;
  padding: var(--space-1) var(--space-3);
}
</style>
