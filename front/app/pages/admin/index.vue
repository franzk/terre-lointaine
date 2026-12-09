<script setup lang="ts">
const { t } = useI18n()
useSeoMeta({ title: () => t('admin.home.title') })

const session = useAuthSession()
const universe = await useAdminUniverse()
const pending = ref(false)
const error = ref('')

const exportUrl = computed(() =>
  universe.value ? `/api/admin/universes/${encodeURIComponent(universe.value.id)}/export` : null,
)

async function logout() {
  pending.value = true
  error.value = ''
  try {
    await apiWrite('POST', '/api/auth/logout')
    session.value = null
    await navigateTo('/admin/connexion')
  } catch {
    error.value = t('admin.errors.network')
  } finally {
    pending.value = false
  }
}
</script>

<template>
  <AdminPanel :title="t('admin.home.title')">
    <p v-if="error" class="form__error" role="alert">{{ error }}</p>
    <p>{{ t('admin.home.welcome', { username: session?.username ?? '' }) }}</p>

    <p v-if="!universe" class="form__hint">{{ t('admin.home.noUniverse') }}</p>
    <nav v-else class="admin-menu">
      <NuxtLink class="admin-menu__item" to="/admin/import">
        <span class="admin-menu__label">{{ t('admin.home.import') }}</span>
        <span class="admin-menu__hint">{{ t('admin.home.importHint') }}</span>
      </NuxtLink>
      <NuxtLink class="admin-menu__item" to="/admin/fiches">
        <span class="admin-menu__label">{{ t('admin.home.entries') }}</span>
        <span class="admin-menu__hint">{{ t('admin.home.entriesHint') }}</span>
      </NuxtLink>
      <NuxtLink class="admin-menu__item" to="/admin/recits">
        <span class="admin-menu__label">{{ t('admin.home.stories') }}</span>
        <span class="admin-menu__hint">{{ t('admin.home.storiesHint') }}</span>
      </NuxtLink>
      <a v-if="exportUrl" class="admin-menu__item" :href="exportUrl" download>
        <span class="admin-menu__label">{{ t('admin.home.export') }}</span>
        <span class="admin-menu__hint">{{ t('admin.home.exportHint') }}</span>
      </a>
    </nav>

    <button class="button button--secondary" type="button" :disabled="pending" @click="logout">
      {{ t('admin.home.logout') }}
    </button>
  </AdminPanel>
</template>

<style scoped lang="scss">
.admin-menu {
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
  margin: var(--space-6) 0;

  &__item {
    display: flex;
    flex-direction: column;
    gap: var(--space-1);
    padding: var(--space-3) var(--space-4);
    color: var(--color-ink);
    text-decoration: none;
    background: var(--color-surface);
    border: var(--line-thin) solid var(--color-line);
    border-radius: 2px;
  }

  &__label {
    font-weight: 500;
  }

  &__hint {
    font-size: var(--font-size-sm);
    color: var(--color-ink-muted);
  }
}
</style>
