<script setup lang="ts">
defineProps<{ title: string }>()
</script>

<template>
  <main class="admin-panel">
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

  &__title {
    margin: 0 0 var(--space-6);
    font-size: var(--font-size-2xl);
    font-weight: 500;
  }
}
</style>
