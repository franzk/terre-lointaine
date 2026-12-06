<script setup lang="ts">
import type { AuthSession } from '~/utils/admin-redirect'

const { t } = useI18n()
useSeoMeta({ title: () => t('admin.login.title') })

const session = useAuthSession()
const username = ref('')
const password = ref('')
const pending = ref(false)
const error = ref('')

const messages: Record<number, string> = {
  400: 'admin.errors.credentials',
  401: 'admin.errors.credentials',
  429: 'admin.errors.throttled',
  503: 'admin.errors.busy',
}

async function submit() {
  pending.value = true
  error.value = ''
  try {
    session.value = await apiWrite<AuthSession>('POST', '/api/auth/login', {
      username: username.value.trim(),
      password: password.value,
    })
    password.value = ''
    await navigateTo('/admin')
  } catch (e) {
    error.value = t(messages[errorStatus(e)] ?? 'admin.errors.network')
  } finally {
    pending.value = false
  }
}
</script>

<template>
  <AdminPanel :title="t('admin.login.title')">
    <form class="form" @submit.prevent="submit">
      <p v-if="error" class="form__error" role="alert">{{ error }}</p>
      <div class="form__field">
        <label class="form__label" for="login-username">{{ t('admin.fields.username') }}</label>
        <input
          id="login-username"
          v-model="username"
          class="form__input"
          name="username"
          autocomplete="username"
          autocapitalize="none"
          spellcheck="false"
          maxlength="40"
          required
        />
      </div>
      <div class="form__field">
        <label class="form__label" for="login-password">{{ t('admin.fields.password') }}</label>
        <input
          id="login-password"
          v-model="password"
          class="form__input"
          type="password"
          name="password"
          autocomplete="current-password"
          maxlength="72"
          required
        />
      </div>
      <button class="button" type="submit" :disabled="pending">
        {{ t('admin.login.submit') }}
      </button>
    </form>
  </AdminPanel>
</template>
