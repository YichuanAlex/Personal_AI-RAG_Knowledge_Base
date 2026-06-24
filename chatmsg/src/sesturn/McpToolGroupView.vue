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
          <span data-slot="mcp-tool-group-summary" class="flex min-w-0 flex-1 items-center gap-2">
            <span data-slot="mcp-tool-group-icon" style="display: flex"><Icon name="mcp" size="small" /></span>
            <span
              data-slot="mcp-tool-group-summary-text"
              :data-shimmer="props.busy ? '' : undefined"
            >{{ summaryText }}</span>
          </span>
          <span data-slot="mcp-tool-group-trigger-tail" class="mcp-tool-group-trigger-tail">
            <span
              v-if="durationLabel"
              data-slot="mcp-tool-group-duration"
              class="tabular-nums"
            >{{ durationLabel }}</span>
            <span
              data-slot="mcp-tool-group-chevron"
              :data-placeholder="hasExpandableContent ? undefined : ''"
              aria-hidden="true"
            >
              <Icon v-if="hasExpandableContent" name="chevron-down" size="small" />
            </span>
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
import { computePartWallClockSeconds } from "./turnTimeUtils"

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

const anyPartRunning = computed(() =>
  props.parts.some((x) => {
    const status = x.part.state?.status
    return status === "running" || status === "pending"
  }),
)

const groupInProgress = computed(() => Boolean(props.busy) || anyPartRunning.value)

const durationTick = ref(0)
watch(
  groupInProgress,
  (active, _, onCleanup) => {
    if (!active) return
    const id = window.setInterval(() => {
      durationTick.value++
    }, 1000)
    onCleanup(() => window.clearInterval(id))
  },
  { immediate: true },
)

const groupDurationSeconds = computed(() => {
  void durationTick.value
  return computePartWallClockSeconds(
    props.parts.map((x) => ({ part: x.part })),
    { useNowIfIncomplete: groupInProgress.value },
  )
})

const durationLabel = computed(() => {
  const sec = groupDurationSeconds.value
  if (!sec || sec <= 0) return undefined
  return t("ui.sessionTurn.process.toolDuration", { seconds: sec })
})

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
