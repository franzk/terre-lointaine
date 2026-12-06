<script setup lang="ts">
import { hasChanges, summaryRows, type ImportReport } from '~/utils/import-report'

const { t } = useI18n()
useSeoMeta({ title: () => t('admin.import.title') })

const universe = await useAdminUniverse()
// État partagé (useState) : il survit au passage par la connexion si la session expire en cours d'import.
const text = useState('admin-import-text', () => '')
const fileName = ref('')
const report = ref<ImportReport | null>(null)
const pending = ref(false)
const error = ref('')

const base = computed(() => `/api/admin/universes/${encodeURIComponent(universe.value?.id ?? '')}`)
const rows = computed(() => (report.value ? summaryRows(report.value) : []))
const canApply = computed(
  () => !!report.value?.valid && !report.value.applied && hasChanges(report.value),
)

async function pickFile(event: Event) {
  const file = (event.target as HTMLInputElement).files?.[0]
  report.value = null
  error.value = ''
  if (!file) return
  try {
    text.value = await file.text()
    fileName.value = file.name
  } catch {
    error.value = t('admin.import.errorsHttp.fileRead')
  }
}

function edited() {
  // Le texte a changé : l'aperçu précédent ne vaut plus.
  report.value = null
  fileName.value = ''
}

function httpMessage(e: unknown): string {
  const key = `admin.import.errorsHttp.${errorStatus(e)}`
  return t(key) === key ? t('admin.errors.network') : t(key)
}

async function check() {
  if (!text.value.trim()) return
  if (!universe.value) {
    error.value = t('admin.home.noUniverse')
    return
  }
  pending.value = true
  error.value = ''
  report.value = null
  try {
    report.value = await apiWrite<ImportReport>('POST', `${base.value}/import/preview`, text.value)
  } catch (e) {
    error.value = httpMessage(e)
  } finally {
    pending.value = false
  }
}

async function apply() {
  if (!report.value) return
  pending.value = true
  error.value = ''
  try {
    report.value = await apiWrite<ImportReport>(
      'POST',
      `${base.value}/import?revision=${report.value.revision}`,
      text.value,
    )
  } catch (e) {
    // 422 : le lot est devenu invalide entre-temps ; le rapport est dans le corps de la réponse.
    const data = (e as { data?: ImportReport }).data
    if (errorStatus(e) === 422 && data?.errors) report.value = data
    else {
      // 409 : l'aperçu est périmé, il faut vérifier à nouveau (on retire le bouton « Importer »).
      if (errorStatus(e) === 409) report.value = null
      error.value = httpMessage(e)
    }
  } finally {
    pending.value = false
  }
}

function reset() {
  text.value = ''
  fileName.value = ''
  report.value = null
  error.value = ''
}

function counts(c: {
  created?: number
  updated?: number
  unchanged?: number
  added?: number
  existing?: number
}) {
  return c.added !== undefined
    ? t('admin.import.relationCounts', { added: c.added, existing: c.existing })
    : t('admin.import.counts', { created: c.created, updated: c.updated, unchanged: c.unchanged })
}
</script>

<template>
  <AdminPanel :title="t('admin.import.title')" wide back>
    <p class="form__hint">{{ t('admin.import.intro') }}</p>

    <form v-if="!report?.applied" class="form import" @submit.prevent="check">
      <div class="form__field">
        <label class="form__label" for="import-file">{{ t('admin.import.file') }}</label>
        <input
          id="import-file"
          class="form__input"
          type="file"
          accept=".json,application/json"
          @change="pickFile"
        />
      </div>
      <div class="form__field">
        <label class="form__label" for="import-text">{{ t('admin.import.paste') }}</label>
        <textarea
          id="import-text"
          v-model="text"
          class="form__input import__text"
          rows="6"
          spellcheck="false"
          autocapitalize="none"
          @input="edited"
        />
      </div>
      <p v-if="error" class="form__error" role="alert">{{ error }}</p>
      <button class="button" type="submit" :disabled="pending || !text.trim()">
        {{ t('admin.import.check') }}
      </button>
    </form>

    <section v-if="report" class="report" aria-live="polite">
      <p class="report__status" :data-ok="report.valid">
        <template v-if="report.applied">{{ t('admin.import.applied') }}</template>
        <template v-else-if="!report.valid">{{ t('admin.import.invalid') }}</template>
        <template v-else-if="!canApply">{{ t('admin.import.nothingToDo') }}</template>
        <template v-else>{{ t('admin.import.valid') }}</template>
      </p>

      <div v-if="report.errorCount > 0" class="report__block">
        <h2 class="report__heading">{{ t('admin.import.errors', { n: report.errorCount }) }}</h2>
        <p v-if="report.errorCount > report.errors.length" class="form__hint">
          {{
            t('admin.import.errorsTruncated', { shown: report.errors.length, n: report.errorCount })
          }}
        </p>
        <ul class="issues">
          <li v-for="(issue, i) in report.errors" :key="i" class="issues__item issues__item--error">
            <span class="issues__message">{{ issue.message }}</span>
            <code v-if="issue.path" class="issues__where">{{ issue.path }}</code>
            <code v-else-if="issue.objectId" class="issues__where"
              >{{ issue.objectId }} ({{ t('admin.import.existing') }})</code
            >
          </li>
        </ul>
      </div>

      <div v-if="rows.length" class="report__block">
        <h2 class="report__heading">{{ t('admin.import.summary') }}</h2>
        <dl class="summary">
          <template v-for="row in rows" :key="row.key">
            <dt>{{ t(`admin.import.collections.${row.key}`) }}</dt>
            <dd>{{ counts(row.counts) }}</dd>
          </template>
        </dl>
      </div>

      <details v-if="report.warnings.length" class="report__block">
        <summary class="report__heading">
          {{ t('admin.import.warnings', { n: report.warnings.length }) }}
        </summary>
        <ul class="issues">
          <li v-for="(issue, i) in report.warnings" :key="i" class="issues__item">
            <span class="issues__message">{{ issue.message }}</span>
            <code v-if="issue.path" class="issues__where">{{ issue.path }}</code>
          </li>
        </ul>
      </details>

      <details v-if="report.changes.length" class="report__block">
        <summary class="report__heading">
          {{ t('admin.import.changes', { n: report.changes.length }) }}
        </summary>
        <ul class="changes">
          <li v-for="change in report.changes" :key="`${change.collection}/${change.id}`">
            <span>{{ change.title }}</span>
            <span class="changes__meta">
              {{ t(`admin.import.collections.${change.collection}`) }} ·
              {{ t(`admin.import.kinds.${change.kind}`) }}
            </span>
          </li>
        </ul>
      </details>

      <p v-if="error && report" class="form__error" role="alert">{{ error }}</p>
      <div class="report__actions">
        <button v-if="canApply" class="button" type="button" :disabled="pending" @click="apply">
          {{ t('admin.import.apply') }}
        </button>
        <NuxtLink v-if="report.applied" class="button" to="/admin/fiches">{{
          t('admin.import.goToEntries')
        }}</NuxtLink>
        <button v-if="report.applied" class="button button--secondary" type="button" @click="reset">
          {{ t('admin.import.again') }}
        </button>
      </div>
    </section>
  </AdminPanel>
</template>

<style scoped lang="scss">
.import__text {
  font-family: ui-monospace, monospace;
  font-size: var(--font-size-sm);
  resize: vertical;
}

.report {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
  margin-top: var(--space-6);

  &__status {
    margin: 0;
    padding: var(--space-3);
    background: var(--color-surface);
    border-left: 3px solid var(--color-danger);

    &[data-ok='true'] {
      border-left-color: var(--color-accent);
    }
  }

  &__heading {
    margin: 0 0 var(--space-2);
    font-size: var(--font-size-base);
    font-weight: 500;
    cursor: default;
  }

  details > &__heading {
    cursor: pointer;
  }

  &__actions {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-3);
  }
}

.issues,
.changes {
  margin: 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
}

.issues__item {
  display: flex;
  flex-direction: column;
  gap: var(--space-1);
  padding: var(--space-2) var(--space-3);
  background: var(--color-surface);
  border-left: 3px solid var(--color-line);

  &--error {
    border-left-color: var(--color-danger);
  }
}

.issues__where {
  font-size: var(--font-size-sm);
  color: var(--color-ink-muted);
  overflow-wrap: anywhere;
}

.changes li {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: var(--space-2);
  padding-bottom: var(--space-2);
  border-bottom: var(--line-thin) solid var(--color-line);
}

.changes__meta {
  font-size: var(--font-size-sm);
  color: var(--color-ink-muted);
}

.summary {
  display: grid;
  grid-template-columns: max-content 1fr;
  gap: var(--space-1) var(--space-4);
  margin: 0;

  dt {
    color: var(--color-ink-muted);
  }

  dd {
    margin: 0;
  }
}

.button {
  display: inline-flex;
  align-items: center;
  text-decoration: none;
}
</style>
