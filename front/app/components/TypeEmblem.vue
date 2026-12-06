<script setup lang="ts">
/**
 * Composition vectorielle d'une rubrique (esprit plan d'architecte, traits fins).
 * Décorative : le libellé de la tuile porte le sens.
 */
defineProps<{ typeId: string }>()
</script>

<template>
  <svg class="emblem" viewBox="0 0 160 96" aria-hidden="true" focusable="false">
    <g v-if="typeId === 'character'">
      <line x1="80" y1="22" x2="80" y2="40" />
      <line x1="40" y1="40" x2="120" y2="40" />
      <line x1="40" y1="40" x2="40" y2="58" />
      <line x1="120" y1="40" x2="120" y2="58" />
      <line x1="80" y1="40" x2="80" y2="58" />
      <line x1="120" y1="72" x2="120" y2="82" />
      <circle cx="68" cy="16" r="6" />
      <circle cx="92" cy="16" r="6" />
      <line x1="74" y1="16" x2="86" y2="16" />
      <circle cx="40" cy="64" r="6" />
      <circle cx="80" cy="64" r="6" />
      <circle cx="120" cy="64" r="6" />
      <circle cx="120" cy="88" r="4" class="accent" />
    </g>
    <g v-else-if="typeId === 'event'">
      <line x1="8" y1="48" x2="152" y2="48" />
      <line v-for="x in [20, 44, 68, 92, 116, 140]" :key="x" :x1="x" y1="44" :x2="x" y2="52" />
      <rect x="44" y="30" width="48" height="8" class="accent" />
      <circle cx="116" cy="34" r="4" />
      <line x1="56" y1="62" x2="128" y2="62" stroke-dasharray="3 3" />
      <line x1="56" y1="74" x2="104" y2="74" stroke-dasharray="3 3" />
      <circle cx="72" cy="62" r="3" />
      <circle cx="96" cy="74" r="3" />
    </g>
    <g v-else-if="typeId === 'place'">
      <path d="M14 70 C34 40 52 78 72 50 S112 22 146 44" />
      <path d="M20 84 C46 64 70 90 96 70 S130 58 150 74" stroke-dasharray="2 4" />
      <circle cx="72" cy="50" r="5" class="accent" />
      <circle cx="112" cy="36" r="3" />
      <rect x="40" y="16" width="80" height="64" fill="none" stroke-dasharray="1 5" />
    </g>
    <g v-else-if="typeId === 'people'">
      <circle cx="60" cy="48" r="26" />
      <circle cx="100" cy="48" r="26" />
      <circle cx="80" cy="30" r="26" />
      <circle cx="80" cy="42" r="4" class="accent" />
    </g>
    <g v-else-if="typeId === 'principle'">
      <polygon points="80,10 128,86 32,86" />
      <circle cx="80" cy="60" r="16" />
      <line x1="80" y1="10" x2="80" y2="86" />
      <circle cx="80" cy="60" r="3" class="accent" />
    </g>
    <g v-else>
      <rect x="36" y="18" width="40" height="28" />
      <rect x="84" y="18" width="40" height="28" />
      <rect x="36" y="54" width="40" height="28" />
      <rect x="84" y="54" width="40" height="28" class="accent-stroke" />
    </g>
  </svg>
</template>

<style scoped lang="scss">
.emblem {
  width: 100%;
  height: auto;
  fill: none;
  stroke: var(--color-ink);
  stroke-width: 1;
  vector-effect: non-scaling-stroke;

  .accent {
    fill: var(--color-accent);
    stroke: var(--color-accent);
  }

  .accent-stroke {
    stroke: var(--color-accent);
  }
}
</style>
