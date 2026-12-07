<script setup lang="ts">
/**
 * Frise en SVG : temps vers le bas (mobile) ou vers la droite (grand écran), pistes en parallèle.
 * d3-zoom : pincer/molette étire l'axe du temps (le texte garde sa taille), glisser déplace la vue.
 */
import { select } from 'd3-selection'
import { zoom, zoomIdentity, type ZoomBehavior, type ZoomTransform } from 'd3-zoom'
import {
  compressedScale,
  formatAxisValue,
  placeEvents,
  type Timeline,
  type TimelineEvent,
} from '~/utils/timeline'

const props = defineProps<{
  timeline: Timeline
  horizontal: boolean
  selectedId: string | null
  storageKey: string
}>()
const emit = defineEmits<{ select: [id: string] }>()
const { t } = useI18n()

const svg = ref<SVGSVGElement | null>(null)
const size = reactive({ width: 320, height: 480 })
const k = ref(1)
const timeOffset = ref(0)
const crossOffset = ref(0)

// Gabarits (pixels).
const AXIS = computed(() => (props.horizontal ? 32 : 76))
const HEAD = computed(() => (props.horizontal ? 0 : 30))
const COLUMN = computed(() => (props.horizontal ? 34 : 150))
const LANE_GAP = 12
const PAD = 24

const scale = computed(() =>
  compressedScale(
    props.timeline.events.flatMap((e) => (e.end ? [e.start.value, e.end.value] : [e.start.value])),
  ),
)
const labelExtent = (e: TimelineEvent) =>
  props.horizontal ? Math.min(e.title.length * 7 + 18, 200) : 24
/** Colonnes recalculées par paliers de zoom (×2) seulement : rien ne saute pendant un pincement. */
const layoutK = computed(() => 2 ** Math.floor(Math.log2(k.value)))
const layout = computed(() => {
  const kk = layoutK.value
  const { lanes, placed } = placeEvents(props.timeline, (v) => scale.value.at(v) * kk, labelExtent)
  const ratio = k.value / kk
  return { lanes, placed: placed.map((p) => ({ ...p, from: p.from * ratio, to: p.to * ratio })) }
})

/** Début de chaque piste sur l'axe transverse (avant déplacement). */
const laneStarts = computed(() => {
  let at = 0
  return layout.value.lanes.map((lane) => {
    const start = at
    at += lane.columns * COLUMN.value + LANE_GAP
    return start
  })
})
const crossLength = computed(() => {
  const n = layout.value.lanes.length
  return n ? laneStarts.value[n - 1]! + layout.value.lanes[n - 1]!.columns * COLUMN.value : 0
})

/** Coordonnées écran : t = position sur l'axe du temps (zoom compris), c = position transverse. */
const ORIGIN = computed(() => AXIS.value + HEAD.value + PAD)
const timePos = (t: number) => ORIGIN.value + t + timeOffset.value
const crossPos = (c: number) =>
  (props.horizontal ? HEAD.value + AXIS.value : AXIS.value) + 8 + c + crossOffset.value
const point = (t: number, c: number) =>
  props.horizontal ? { x: timePos(t), y: crossPos(c) } : { x: crossPos(c), y: timePos(t) }

const axisTicks = computed(() => {
  const min = props.horizontal ? 72 : 28
  const ticks: { value: number; pos: number }[] = []
  let last = -Infinity
  for (const stop of scale.value.stops) {
    const pos = stop.pos * k.value
    if (pos - last >= min) {
      ticks.push({ value: stop.value, pos })
      last = pos
    }
  }
  return ticks
})
const root = computed(() => props.timeline.parentId === null)

const items = computed(() =>
  layout.value.placed.map((p) => {
    const c =
      laneStarts.value[p.lane]! +
      p.column * COLUMN.value +
      (props.horizontal ? COLUMN.value / 2 : 10)
    const a = point(p.from, c)
    const b = point(p.to, c)
    const max = props.horizontal ? 26 : 17
    const title = p.event.title.length > max ? `${p.event.title.slice(0, max - 1)}…` : p.event.title
    const label = props.horizontal ? { x: b.x + 10, y: a.y + 4 } : { x: a.x + 12, y: a.y + 4 }
    const approximate = p.event.start.approximate || !!p.event.end?.approximate
    return { ...p, a, b, title, label, approximate, period: p.to > p.from }
  }),
)

// --- Zoom ---
let behavior: ZoomBehavior<SVGSVGElement, unknown> | null = null
let last: ZoomTransform = zoomIdentity
function onZoom(transform: ZoomTransform) {
  const time = props.horizontal ? transform.x : transform.y
  const cross = props.horizontal ? transform.y : transform.x
  const lastCross = props.horizontal ? last.y : last.x
  // Pincer n'étire que le temps : la translation transverse ne suit que les glissements.
  if (transform.k === last.k) crossOffset.value = clampCross(crossOffset.value + cross - lastCross)
  k.value = transform.k
  // d3-zoom garde fixe (ORIGIN + pos) * k + x sous le doigt : on retranche l'origine, fixe à l'écran.
  timeOffset.value = time + ORIGIN.value * (transform.k - 1)
  last = transform
  save()
}
function clampCross(value: number) {
  const visible = (props.horizontal ? size.height - HEAD.value : size.width) - AXIS.value - 16
  const min = Math.min(0, visible - crossLength.value)
  return Math.max(min, Math.min(0, value))
}
function save() {
  try {
    sessionStorage.setItem(
      props.storageKey,
      JSON.stringify({ k: k.value, t: timeOffset.value, c: crossOffset.value }),
    )
  } catch {
    /* stockage indisponible : on ne garde pas la position */
  }
}
function restore(): { k: number; t: number; c: number } | null {
  try {
    const raw = sessionStorage.getItem(props.storageKey)
    const saved = raw ? JSON.parse(raw) : null
    return saved && [saved.k, saved.t, saved.c].every(Number.isFinite) ? saved : null
  } catch {
    return null
  }
}

function apply(kk: number, time: number, cross: number) {
  if (!svg.value || !behavior) return
  crossOffset.value = clampCross(cross)
  const x = time - ORIGIN.value * (kk - 1)
  const transform = props.horizontal
    ? zoomIdentity.translate(x, 0).scale(kk)
    : zoomIdentity.translate(0, x).scale(kk)
  last = transform
  select(svg.value).call(behavior.transform, transform)
}

function zoomBy(factor: number) {
  if (svg.value && behavior) select(svg.value).call(behavior.scaleBy, factor)
}
function reset() {
  apply(1, 0, 0)
}
defineExpose({ zoomBy, reset })

let observer: ResizeObserver | null = null
onMounted(() => {
  if (!svg.value) return
  observer = new ResizeObserver(([entry]) => {
    if (!entry) return
    size.width = entry.contentRect.width
    size.height = entry.contentRect.height
  })
  observer.observe(svg.value)
  // Première mesure tout de suite : la restauration recadre avec la vraie taille.
  const box = svg.value.getBoundingClientRect()
  size.width = box.width
  size.height = box.height
  behavior = zoom<SVGSVGElement, unknown>()
    .scaleExtent([0.1, 40])
    .on('zoom', (event: { transform: ZoomTransform }) => onZoom(event.transform))
  select(svg.value).call(behavior).on('dblclick.zoom', null)
  restoreOrReset()
})
function restoreOrReset() {
  const saved = restore()
  if (saved) apply(saved.k, saved.t, saved.c)
  else reset()
}
onBeforeUnmount(() => {
  observer?.disconnect()
  if (svg.value) select(svg.value).on('.zoom', null)
})
// storageKey dépend du sens : on retrouve la position mémorisée pour ce sens.
watch(
  () => props.storageKey,
  () => restoreOrReset(),
)
watch([crossLength, () => size.width, () => size.height], () => {
  const clamped = clampCross(crossOffset.value)
  if (clamped !== crossOffset.value) {
    crossOffset.value = clamped
    save()
  }
})
</script>

<template>
  <svg
    ref="svg"
    class="chart"
    :class="{ 'chart--horizontal': horizontal }"
    role="group"
    :aria-label="t('timeline.chartLabel')"
  >
    <!-- Pistes -->
    <g v-for="(lane, i) in layout.lanes" :key="lane.id ?? '_'">
      <rect
        v-if="horizontal"
        class="chart__lane"
        :x="0"
        :y="crossPos(laneStarts[i]!)"
        :width="size.width"
        :height="lane.columns * COLUMN"
      />
      <rect
        v-else
        class="chart__lane"
        :x="crossPos(laneStarts[i]!)"
        :y="0"
        :width="lane.columns * COLUMN"
        :height="size.height"
      />
    </g>

    <!-- Axe -->
    <g class="chart__axis">
      <template v-for="tick in axisTicks" :key="tick.value">
        <text v-if="horizontal" :x="timePos(tick.pos)" :y="AXIS - 12" text-anchor="middle">
          {{ formatAxisValue(tick.value, timeline.unit, root) }}
        </text>
        <text v-else :x="AXIS - 8" :y="timePos(tick.pos) + 4" text-anchor="end">
          {{ formatAxisValue(tick.value, timeline.unit, root) }}
        </text>
      </template>
      <template v-for="b in scale.breaks" :key="b">
        <text
          class="chart__break"
          :x="horizontal ? timePos(b * k) : AXIS - 8"
          :y="horizontal ? AXIS - 12 : timePos(b * k) + 5"
          :text-anchor="horizontal ? 'middle' : 'end'"
        >
          ≈
        </text>
      </template>
    </g>

    <!-- Événements -->
    <g
      v-for="item in items"
      :key="item.event.id"
      class="chart__event"
      :class="{
        'chart__event--selected': item.event.id === selectedId,
        'chart__event--approx': item.approximate,
      }"
      role="button"
      tabindex="0"
      :aria-label="item.event.title"
      @click="emit('select', item.event.id)"
      @keydown.enter.prevent="emit('select', item.event.id)"
      @keydown.space.prevent="emit('select', item.event.id)"
    >
      <line
        v-if="item.period"
        class="chart__period"
        :x1="item.a.x"
        :y1="item.a.y"
        :x2="item.b.x"
        :y2="item.b.y"
      />
      <circle class="chart__dot" :cx="item.a.x" :cy="item.a.y" r="6" />
      <circle
        v-if="item.event.hasChildren"
        class="chart__ring"
        :cx="item.a.x"
        :cy="item.a.y"
        r="10"
      />
      <text class="chart__label" :x="item.label.x" :y="item.label.y">{{ item.title }}</text>
    </g>

    <!-- En-têtes de pistes (au-dessus du reste) -->
    <g class="chart__heads">
      <rect
        v-if="!horizontal"
        x="0"
        y="0"
        :width="size.width"
        :height="HEAD"
        class="chart__head-bg"
      />
      <rect
        v-else
        x="0"
        y="0"
        :width="size.width"
        :height="AXIS"
        class="chart__head-bg chart__head-bg--clear"
      />
      <text
        v-for="(lane, i) in layout.lanes"
        :key="lane.id ?? '_'"
        class="chart__head"
        :x="horizontal ? 8 : crossPos(laneStarts[i]!) + 4"
        :y="horizontal ? crossPos(laneStarts[i]!) - 2 : 20"
      >
        {{ lane.title || (layout.lanes.length > 1 ? t('timeline.defaultTrack') : '') }}
      </text>
    </g>
  </svg>
</template>

<style scoped lang="scss">
.chart {
  display: block;
  width: 100%;
  height: 100%;
  touch-action: none;
  user-select: none;
  cursor: grab;
  background: var(--color-surface);
  font-family: var(--font-sans);

  &__lane {
    fill: var(--color-ground);
    opacity: 0.55;
  }

  &__axis text {
    fill: var(--color-ink-muted);
    font-size: 11px;
  }

  &__break {
    font-size: 16px !important;
    fill: var(--color-accent) !important;
  }

  &__event {
    cursor: pointer;
    outline: none;

    &:focus-visible .chart__dot {
      stroke: var(--color-focus);
      stroke-width: 3;
    }
  }

  &__dot {
    fill: var(--color-accent);
    stroke: var(--color-surface);
    stroke-width: 2;
  }

  &__ring {
    fill: none;
    stroke: var(--color-accent);
    stroke-width: 1.5;
  }

  &__period {
    stroke: var(--color-accent);
    stroke-width: 6;
    stroke-linecap: round;
    opacity: 0.55;
  }

  &__event--approx {
    .chart__dot {
      fill: var(--color-surface);
      stroke: var(--color-accent);
      stroke-dasharray: 3 2;
    }

    .chart__period {
      stroke-dasharray: 8 5;
      stroke-linecap: butt;
    }
  }

  &__event--selected {
    .chart__dot,
    .chart__period {
      fill: var(--color-ink);
      stroke: var(--color-ink);
    }

    .chart__label {
      font-weight: 600;
    }
  }

  &__label {
    fill: var(--color-ink);
    font-size: 12px;
  }

  &__head-bg {
    fill: var(--color-surface);

    &--clear {
      opacity: 0;
    }
  }

  &__head {
    fill: var(--color-ink-muted);
    font-size: 11px;
    letter-spacing: 0.06em;
    text-transform: uppercase;
  }
}
</style>
