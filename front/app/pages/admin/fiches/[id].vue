<script setup lang="ts">
import { entryPath, type EntryState } from '~/utils/editorial'

interface EntryPreview {
  id: string
  typeId: string
  typeLabel: string
  title: string
  state: EntryState
  html: string
}

const { t } = useI18n()
const route = useRoute()
const universe = await useAdminUniverse()
const id = computed(() => String(route.params.id))
const base = computed(() => `/api/admin/universes/${encodeURIComponent(universe.value?.id ?? '')}`)
const {
  data: entry,
  error: loadError,
  refresh,
} = await useFetch<EntryPreview>(() => `${base.value}/entries/${encodeURIComponent(id.value)}`, {
  key: () => `admin-entry-${id.value}`,
})
redirectOnUnauthorized(loadError)
useSeoMeta({ title: () => entry.value?.title ?? t('admin.entries.preview') })

const busy = ref(false)
const error = ref('')

async function act(action: 'publish' | 'unpublish') {
  busy.value = true
  error.value = ''
  try {
    await apiWrite('POST', `${base.value}/entries/${encodeURIComponent(id.value)}/${action}`)
    await refresh()
  } catch {
    error.value = t('admin.errors.network')
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <AdminPanel :title="entry?.title ?? t('admin.entries.preview')" wide back>
    <p v-if="loadError" class="form__error" role="alert">{{ t('public.notFound') }}</p>
    <template v-if="entry">
      <p class="meta">
        {{ entry.typeLabel }} · <strong>{{ t(`admin.states.${entry.state}`) }}</strong> ·
        {{ t('admin.entries.preview') }}
      </p>
      <p v-if="error" class="form__error" role="alert">{{ error }}</p>
      <div class="actions">
        <button
          v-if="entry.state !== 'PUBLISHED'"
          class="button"
          type="button"
          :disabled="busy"
          @click="act('publish')"
        >
          {{ t('admin.entries.publish') }}
        </button>
        <button
          v-if="entry.state !== 'DRAFT'"
          class="button button--secondary"
          type="button"
          :disabled="busy"
          @click="act('unpublish')"
        >
          {{ t('admin.entries.unpublish') }}
        </button>
        <NuxtLink v-if="entry.state !== 'DRAFT'" class="actions__link" :to="entryPath(entry.id)">
          {{ t('admin.entries.publicPage') }}
        </NuxtLink>
        <NuxtLink class="actions__link" to="/admin/fiches">{{ t('admin.entries.title') }}</NuxtLink>
      </div>
      <!-- HTML produit et assaini par l'API (liste blanche OWASP). -->
      <!-- eslint-disable-next-line vue/no-v-html -->
      <article class="rich-text" v-html="entry.html" />
    </template>
  </AdminPanel>
</template>

<style scoped lang="scss">
.meta {
  color: var(--color-ink-muted);
  font-size: var(--font-size-sm);
}

.actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-3);
  margin-bottom: var(--space-6);

  &__link {
    color: var(--color-ink);
  }
}
</style>
