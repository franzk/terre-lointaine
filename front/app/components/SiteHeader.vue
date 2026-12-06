<script setup lang="ts">
const { t } = useI18n()
</script>

<template>
  <header class="site-header">
    <NuxtLink class="site-header__home" to="/">{{ t('portal.title') }}</NuxtLink>
  </header>
</template>

<style scoped lang="scss">
.site-header {
  max-width: var(--layout-max-width);
  margin: 0 auto;
  padding: var(--space-4) var(--space-4) 0;

  &__home {
    color: var(--color-ink-muted);
    font-size: var(--font-size-sm);
    letter-spacing: 0.08em;
    text-transform: uppercase;
    text-decoration: none;
  }
}
</style>
