<template>
  <div
    data-component="mcp-tool-group"
    :data-busy="props.busy ? '' : undefined"
    :data-expanded="showExpanded ? '' : undefined"
    :data-has-error="hasError ? '' : undefined"
    :data-expandable="hasExpandableContent ? '' : undefined"
  >
    <div data-slot="process-tool-group-row">
        <component
          :is="hasExpandableContent ? 'button' : 'div'"
          type="button"
          data-slot="mcp-tool-group-trigger"
          class="flex w-full items-center gap-2"
          :class="hasExpandableContent ? 'cursor-pointer' : 'cursor-default'"
          :aria-expanded="hasExpandableContent ? expanded : undefined"
          @click.stop="toggleExpanded"
        >
          <span data-slot="mcp-tool-group-summary" class="flex min-w-0 flex-grow items-center gap-2">
            <span data-slot="mcp-tool-group-icon" style="display: flex"><Icon name="mcp" size="small" /></span>
            <span
              data-slot="mcp-tool-group-summary-text"
              :data-shimmer="props.busy ? '' : undefined"
            >{{ summaryText }}</span>
          </span>
          <span v-if="hasExpandableContent" data-slot="mcp-tool-group-chevron" aria-hidden="true">
            <Icon name="chevron-down" size="small" />
          </span>
        </component>
      </div>
    <div v-if="showExpanded" data-slot="mcp-tool-group-content">
      <PartRendererView
        v-for="x in props.parts"
        :key="x.part.id"
        :part="x.part"
        :message="(x.message as any)"
        :hide-details="true"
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
import { useProcessToolGroupErrors } from "./useProcessToolGroupErrors"

const props = defineProps<{
  parts: { messageID: string; message: AssistantMessage; part: ContextToolPart }[]
  server: string
  busy?: boolean
  defaultExpanded?: boolean
}>()

const lang = useLanguage()
const t = (k: string, params?: Record<string, string | number>) => lang.t(k, params)
const pinProcessScroll = inject(turnProcessPinScrollKey, undefined)
const { hasError, hasExpandableContent } = useProcessToolGroupErrors(props.parts)

const expanded = ref(props.defaultExpanded ?? false)
const showExpanded = computed(() => expanded.value && hasExpandableContent.value)

function toggleExpanded() {
  if (!hasExpandableContent.value) return
  const willExpand = !expanded.value
  if (willExpand) pinProcessScroll?.()
  expanded.value = willExpand
}

watch(
  () => props.defaultExpanded,
  (open) => {
    if (open && hasExpandableContent.value) expanded.value = true
  },
)

watch(hasExpandableContent, (expandable) => {
  if (!expandable) expanded.value = false
})

watch(
  hasError,
  (err) => {
    if (err && hasExpandableContent.value) expanded.value = true
  },
  { immediate: true },
)

const summaryText = computed(() =>
  t("ui.sessionTurn.mcpGroup.calledServer", {
    server: props.server,
    count: props.parts.length,
  }),
)
</script>
