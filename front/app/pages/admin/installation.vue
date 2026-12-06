<script setup lang="ts">
import type { AuthSession } from '~/utils/admin-redirect'

const { t } = useI18n()
useSeoMeta({ title: () => t('admin.setup.title') })

const session = useAuthSession()
const token = ref('')
const username = ref('')
const password = ref('')
const pending = ref(false)
const error = ref('')

const messages: Record<number, string> = {
  400: 'admin.errors.invalid',
  401: 'admin.errors.token',
  409: 'admin.errors.alreadySetUp',
  429: 'admin.errors.throttled',
  503: 'admin.errors.busy',
}

async function submit() {
  pending.value = true
  error.value = ''
  try {
    session.value = await apiWrite<AuthSession>('POST', '/api/auth/setup', {
      token: token.value.trim(),
      username: username.value.trim(),
      password: password.value,
    })
    token.value = ''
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
  <AdminPanel :title="t('admin.setup.title')">
    <p class="form__hint">{{ t('admin.setup.intro') }}</p>
    <form class="form" @submit.prevent="submit">
      <p v-if="error" class="form__error" role="alert">{{ error }}</p>
      <div class="form__field">
        <label class="form__label" for="setup-token">{{ t('admin.setup.token') }}</label>
        <input
          id="setup-token"
          v-model="token"
          class="form__input"
          type="password"
          name="setup-token"
          autocomplete="off"
          required
        />
      </div>
      <div class="form__field">
        <label class="form__label" for="setup-username">{{ t('admin.fields.username') }}</label>
        <input
          id="setup-username"
          v-model="username"
          class="form__input"
          name="username"
          autocomplete="username"
          autocapitalize="none"
          spellcheck="false"
          pattern="[A-Za-z0-9._\-]{3,40}"
          maxlength="40"
          aria-describedby="setup-username-hint"
          required
        />
        <p id="setup-username-hint" class="form__hint">{{ t('admin.fields.usernameHint') }}</p>
      </div>
      <div class="form__field">
        <label class="form__label" for="setup-password">{{ t('admin.fields.password') }}</label>
        <input
          id="setup-password"
          v-model="password"
          class="form__input"
          type="password"
          name="password"
          autocomplete="new-password"
          minlength="12"
          maxlength="72"
          aria-describedby="setup-password-hint"
          required
        />
        <p id="setup-password-hint" class="form__hint">{{ t('admin.fields.passwordHint') }}</p>
      </div>
      <button class="button" type="submit" :disabled="pending">
        {{ t('admin.setup.submit') }}
      </button>
    </form>
  </AdminPanel>
</template>
