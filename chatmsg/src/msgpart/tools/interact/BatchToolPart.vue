<template>
  <BasicTool
    icon="mcp"
    :hide-details="props.hideDetails"
    :default-open="props.defaultOpen"
    :force-open="props.forceOpen"
    :locked="props.locked"
    :duration-seconds="props.durationSeconds"
    :trigger="batchTrigger"
  >
    <div v-if="items.length" class="space-y-1">
      <div
        v-for="item in items"
        :key="item.id"
        data-component="batch-child-tool"
        class="rounded-md bg-white/70 px-0 py-0"
      >
        <component :is="resolveRender(item.tool)" v-bind="buildChildProps(item)" />
      </div>
    </div>
    <div v-else data-component="batch-raw-output" class="max-h-64 overflow-y-auto" data-scrollable>
      <MarkdownView :text="fallbackMarkdown" />
    </div>
  </BasicTool>
</template>

<script setup lang="ts">
import { computed } from "vue"
import MarkdownView from "../../../markdown/core/MarkdownView.vue"
import { useI18n } from "../../../widget/context"
import { ToolRegistry, type ToolProps } from "../../registry/ToolRegistry"
import type { ToolComponent } from "../../registry/PartRenderer"
import GenericTool from "../shared/GenericTool.vue"
import BasicTool from "../shared/BasicTool.vue"
import { buildBatchItems } from "./batchToolPartModel"
import type { BatchItem } from "./batchToolPartModel"

const { t } = useI18n()

const props = defineProps<ToolProps>()

const items = computed(() =>
  buildBatchItems(props.input, props.output, {
    fallbackTotalSeconds: props.durationSeconds,
  }),
)

const batchCount = computed(() => items.value.length)
const successCount = computed(() => items.value.filter((it) => it.status === "completed").length)
const failCount = computed(() => items.value.filter((it) => it.status === "error").length)
const summaryText = computed(() =>
  t("ui.tool.batch.summary", { success: successCount.value, fail: failCount.value }),
)

const batchTrigger = computed(() => ({
  title: t("ui.tool.batch"),
  subtitle: t("ui.tool.batch.subtitle", { count: batchCount.value }),
  args: [summaryText.value],
}))

const fallbackMarkdown = computed(() => {
  const text = props.output?.trim() || "(empty)"
  return `\`\`\`json\n${text}\n\`\`\``
})

function resolveRender(tool: string): ToolComponent {
  return (ToolRegistry.render(tool) ?? (GenericTool as unknown as ToolComponent)) as ToolComponent
}

function buildChildProps(item: BatchItem): ToolProps {
  return {
    tool: item.tool,
    input: item.input,
    metadata: { fromBatch: true },
    output: item.output,
    status: item.status,
    hideDetails: false,
    defaultOpen: item.status !== "completed",
    forceOpen: props.forceOpen,
    locked: false,
    durationSeconds: item.durationSeconds,
  }
}
</script>

<style scoped>
[data-component="batch-child-tool"] :deep([data-component="basic-tool"].basic-tool-root) {
  border: none;
  box-shadow: none;
  background: transparent;
}

[data-component="batch-child-tool"] :deep(.basic-tool-content) {
  border-top: none;
}
</style>
