<template>
  <div
    data-component="mcp-tool-group"
    :data-busy="props.busy ? '' : undefined"
    :data-expanded="showExpanded ? '' : undefined"
    :data-has-error="hasError ? '' : undefined"
    :data-expandable="hasExpandableContent ? '' : undefined"
  >
    <ProcessToolErrorTip :text="errorTooltip" :tip-id="errorTipId">
      <div data-slot="process-tool-group-row">
        <component
          :is="hasExpandableContent ? 'button' : 'div'"
          type="button"
          data-slot="mcp-tool-group-trigger"
          class="flex w-full items-center gap-2"
          :class="hasExpandableContent ? 'cursor-pointer' : 'cursor-default'"
          :aria-expanded="hasExpandableContent ? expanded : undefined"
          :aria-describedby="hasError ? errorTipId : undefined"
          @click.stop="toggleExpanded"
        >
          <span data-slot="mcp-tool-group-summary" class="flex min-w-0 flex-grow items-center gap-2">
            <span data-slot="mcp-tool-group-icon" style="display: flex"><Icon name="mcp" size="small" /></span>
            <span
              data-slot="mcp-tool-group-summary-text"
              :data-shimmer="props.busy ? '' : undefined"
            >{{ summaryText }}</span>
          </span>
          <span v-if="hasError" data-slot="mcp-tool-group-error-badge" aria-hidden="true">
            <Icon name="circle-x" size="small" />
          </span>
          <span v-if="hasExpandableContent" data-slot="mcp-tool-group-chevron" aria-hidden="true">
            <Icon name="chevron-down" size="small" />
          </span>
        </component>
      </div>
    </ProcessToolErrorTip>
    <div v-if="showExpanded" data-slot="mcp-tool-group-content" class="space-y-1">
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
import { useProcessToolGroupErrors } from "./useProcessToolGroupErrors"
import ProcessToolErrorTip from "./ProcessToolErrorTip.vue"

const props = defineProps<{
  parts: { messageID: string; message: AssistantMessage; part: ContextToolPart }[]
  server: string
  busy?: boolean
  defaultExpanded?: boolean
}>()

const lang = useLanguage()
const t = (k: string, params?: Record<string, string | number>) => lang.t(k, params)
const pinProcessScroll = inject(turnProcessPinScrollKey, undefined)
const { hasError, errorTooltip, hasExpandableContent } = useProcessToolGroupErrors(props.parts)
const errorTipId = `mcp-tool-error-${props.parts[0]?.part.id ?? props.server}`

const expanded = ref(props.defaultExpanded ?? false)
const showExpanded = computed(() => expanded.value && hasExpandableContent.value)

function toggleExpanded() {
  if (!hasExpandableContent.value) return
  pinProcessScroll?.()
  expanded.value = !expanded.value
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

const summaryText = computed(() =>
  t("ui.sessionTurn.mcpGroup.calledServer", {
    server: props.server,
    count: props.parts.length,
  }),
)
</script>
