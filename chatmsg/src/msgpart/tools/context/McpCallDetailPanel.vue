<template>
  <div data-component="mcp-call-detail" class="mcp-call-detail">
    <section v-if="summaryRows.length" data-slot="mcp-call-detail-summary" class="mcp-call-detail-section">
      <h4 class="mcp-call-detail-heading">{{ t("ui.tool.triggerPreview") }}</h4>
      <dl class="mcp-call-detail-kv">
        <div v-for="row in summaryRows" :key="row.label" class="mcp-call-detail-kv-row">
          <dt>{{ row.label }}</dt>
          <dd>{{ row.value }}</dd>
        </div>
      </dl>
    </section>

    <section
      v-if="argumentsJson"
      data-slot="mcp-call-detail-args"
      class="mcp-call-detail-section"
    >
      <h4 class="mcp-call-detail-heading">{{ t("ui.tool.detailSection.args") }}</h4>
      <pre class="mcp-call-detail-code">{{ argumentsJson }}</pre>
    </section>

    <section
      v-if="outputJson"
      data-slot="mcp-call-detail-output"
      class="mcp-call-detail-section"
    >
      <h4 class="mcp-call-detail-heading">{{ t("ui.tool.detailSection.result") }}</h4>
      <pre class="mcp-call-detail-code">{{ outputJson }}</pre>
    </section>

    <p v-if="!hasContent" data-slot="basic-tool-detail-empty" class="basic-tool-detail-empty">
      {{ emptyText }}
    </p>
  </div>
</template>

<script setup lang="ts">
import { computed } from "vue"
import { useI18n } from "../../../widget/context"
import { buildMcpCallArgSummary, formatJsonForPanel } from "./mcpCallDisplay"

const props = defineProps<{
  toolKey: string
  server?: string
  parsedArguments: Record<string, unknown> | null
  rawArguments: unknown
  output?: string
  emptyText: string
}>()

const { t } = useI18n()

const argSummary = computed(() =>
  buildMcpCallArgSummary(props.parsedArguments, props.rawArguments),
)

const summaryRows = computed(() => {
  const rows: { label: string; value: string }[] = []
  if (props.toolKey) rows.push({ label: "tool_key", value: props.toolKey })
  if (props.server) rows.push({ label: "server", value: props.server })
  if (argSummary.value) rows.push({ label: "arguments", value: argSummary.value })
  return rows
})

const argumentsJson = computed(() =>
  formatJsonForPanel(props.parsedArguments ?? props.rawArguments),
)

const outputJson = computed(() => formatJsonForPanel(props.output))

const hasContent = computed(
  () =>
    summaryRows.value.length > 0 ||
    Boolean(argumentsJson.value) ||
    Boolean(outputJson.value),
)
</script>

<style scoped>
.mcp-call-detail {
  display: flex;
  flex-direction: column;
  gap: 10px;
  width: 100%;
  min-width: 0;
  box-sizing: border-box;
}

.mcp-call-detail-section {
  width: 100%;
  min-width: 0;
  box-sizing: border-box;
}

.mcp-call-detail-heading {
  margin: 0 0 6px;
  font-family: var(--font-family-sans, system-ui, sans-serif);
  font-size: 11px;
  font-weight: 600;
  line-height: 1.3;
  letter-spacing: 0.04em;
  text-transform: uppercase;
  color: var(--text-weak);
}

.mcp-call-detail-kv {
  margin: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.mcp-call-detail-kv-row {
  display: grid;
  grid-template-columns: minmax(72px, 28%) 1fr;
  gap: 8px 10px;
  align-items: start;
  min-width: 0;
}

.mcp-call-detail-kv-row dt {
  margin: 0;
  font-family: ui-monospace, "Cascadia Code", "SF Mono", Consolas, monospace;
  font-size: 11px;
  line-height: 1.45;
  color: var(--text-weak);
  word-break: break-all;
}

.mcp-call-detail-kv-row dd {
  margin: 0;
  font-family: ui-monospace, "Cascadia Code", "SF Mono", Consolas, monospace;
  font-size: 11.5px;
  line-height: 1.45;
  color: var(--text-base);
  white-space: pre-wrap;
  word-break: break-all;
}

.mcp-call-detail-code {
  display: block;
  width: 100%;
  max-width: 100%;
  margin: 0;
  padding: 8px 10px;
  border-radius: 8px;
  border: 1px solid var(--border-weaker-base);
  background: color-mix(in srgb, var(--surface-inset-base) 88%, var(--surface-base));
  font-family: ui-monospace, "Cascadia Code", "SF Mono", Consolas, monospace;
  font-size: 11.5px;
  line-height: 1.5;
  color: var(--text-base);
  white-space: pre-wrap;
  word-break: break-word;
  overflow: visible;
  box-sizing: border-box;
}
</style>
