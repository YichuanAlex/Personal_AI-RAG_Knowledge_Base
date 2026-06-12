<template>
  <div
    data-component="context-tool-group"
    :data-busy="props.busy ? '' : undefined"
    :data-expanded="expanded ? '' : undefined"
  >
    <button
      type="button"
      data-slot="context-tool-group-trigger"
      class="flex w-full cursor-pointer items-center gap-2"
      :aria-expanded="expanded"
      @click.stop="toggleExpanded"
    >
      <span data-slot="context-tool-group-summary" class="flex min-w-0 flex-grow items-center gap-2">
        <span data-slot="context-tool-group-icon"><Icon name="magnifying-glass" size="small" /></span>
        <span
          data-slot="context-tool-group-summary-text"
          :data-shimmer="props.busy ? '' : undefined"
        >{{ summaryText }}</span>
      </span>
      <span data-slot="context-tool-group-chevron" aria-hidden="true">
        <Icon name="chevron-down" size="small" />
      </span>
    </button>
    <div v-if="expanded" data-slot="context-tool-group-content" class="mt-1 space-y-1">
      <PartRendererView
        v-for="x in props.parts"
        :key="x.part.id"
        :part="x.part"
        :message="(x.message as any)"
      />
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, inject, ref, watch } from "vue"
import { type AssistantMessage } from "../shared/sdk/client"
import { useLanguage } from "../runtime/i18n/LanguageContext"
import Icon from "../widget/icon/Icon.vue"
import PartRendererView from "../msgpart/registry/PartRendererView.vue"
import type { ContextToolPart } from "./PartUtils"
import { turnProcessPinScrollKey } from "./turnProcessViewportContext"

/**
 * 路线 1 上下文工具折叠组（连续 read/glob/grep/list 合并展示）
 *
 * 默认折叠为「已收集 X 个文件、Y 次搜索」摘要；点击展开后逐项渲染各 tool part。
 */
const props = defineProps<{
  parts: { messageID: string; message: AssistantMessage; part: ContextToolPart }[]
  busy?: boolean
  defaultExpanded?: boolean
}>()

const lang = useLanguage()
const t = (k: string, params?: Record<string, string | number>) => lang.t(k, params)
const pinProcessScroll = inject(turnProcessPinScrollKey, undefined)

const expanded = ref(props.defaultExpanded ?? false)

function toggleExpanded() {
  pinProcessScroll?.()
  expanded.value = !expanded.value
}

watch(
  () => props.defaultExpanded,
  (open) => {
    if (open) expanded.value = true
  },
)

const counts = computed(() => {
  let read = 0
  let search = 0
  let list = 0
  for (const x of props.parts) {
    const tool = x.part.tool
    if (tool === "read") read++
    else if (tool === "glob" || tool === "grep") search++
    else if (tool === "list") list++
  }
  return { read, search, list }
})

const summaryText = computed(() => {
  const segments: string[] = []
  const c = counts.value
  if (c.read > 0) segments.push(t("ui.sessionTurn.contextGroup.readFiles", { count: c.read }))
  if (c.search > 0) segments.push(t("ui.sessionTurn.contextGroup.searches", { count: c.search }))
  if (c.list > 0) segments.push(t("ui.sessionTurn.contextGroup.lists", { count: c.list }))
  if (segments.length === 0) return t("ui.sessionTurn.contextGroup.collected", { count: props.parts.length })
  return segments.join(t("ui.sessionTurn.contextGroup.separator"))
})
</script>
