<script setup lang="ts">
defineProps<{ title: string; wide?: boolean; back?: boolean }>()
const { t } = useI18n()
</script>

<template>
  <main class="admin-panel" :class="{ 'admin-panel--wide': wide }">
    <NuxtLink v-if="back" class="admin-panel__back" to="/admin">← {{ t('admin.back') }}</NuxtLink>
    <h1 class="admin-panel__title">{{ title }}</h1>
    <slot />
  </main>
</template>

<style scoped lang="scss">
.admin-panel {
  width: 100%;
  max-width: 26rem;
  margin: 0 auto;
  padding: var(--space-8) var(--space-4);

  &--wide {
    max-width: 48rem;
  }

  &__back {
    display: inline-block;
    margin-bottom: var(--space-4);
    color: var(--color-ink-muted);
    font-size: var(--font-size-sm);
  }

  &__title {
    margin: 0 0 var(--space-6);
    font-size: var(--font-size-2xl);
    font-weight: 500;
  }
}
</style>
