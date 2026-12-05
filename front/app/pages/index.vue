<script setup lang="ts">
const { t } = useI18n()

useSeoMeta({
  title: () => t('portal.title'),
  description: () => t('portal.tagline'),
})

const { data: apiStatus } = await useFetch<{ status: string }>('/api/public/status', {
  default: () => ({ status: 'unknown' }),
})
</script>

<template>
  <main class="portal">
    <h1 class="portal__title">{{ t('portal.title') }}</h1>
    <p class="portal__tagline">{{ t('portal.tagline') }}</p>
    <p class="portal__status" :data-status="apiStatus.status">
      {{ apiStatus.status === 'ok' ? t('portal.apiOk') : t('portal.apiDown') }}
    </p>
  </main>
</template>

<style scoped lang="scss">
.portal {
  max-width: var(--layout-max-width);
  margin: 0 auto;
  padding: var(--space-8) var(--space-4);

  &__title {
    font-size: var(--font-size-3xl);
    font-weight: 500;
    letter-spacing: -0.01em;
  }

  &__tagline {
    color: var(--color-ink-muted);
  }

  &__status {
    margin-top: var(--space-6);
    font-size: var(--font-size-sm);
    color: var(--color-ink-muted);
  }
}
</style>
