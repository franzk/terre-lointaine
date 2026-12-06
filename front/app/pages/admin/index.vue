<script setup lang="ts">
const { t } = useI18n()
useSeoMeta({ title: () => t('admin.home.title') })

const session = useAuthSession()
const pending = ref(false)
const error = ref('')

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
    <button class="button button--secondary" type="button" :disabled="pending" @click="logout">
      {{ t('admin.home.logout') }}
    </button>
  </AdminPanel>
</template>
