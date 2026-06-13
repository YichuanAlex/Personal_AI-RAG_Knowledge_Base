<template>
  <div
    data-component="turn-progress-summary"
    :data-busy="busy ? '' : undefined"
    :data-expanded="expanded ? '' : undefined"
  >
    <button
      type="button"
      data-slot="turn-progress-summary-trigger"
      class="flex w-full cursor-pointer items-center gap-2"
      :aria-expanded="expanded"
      :aria-label="expanded ? collapseLabel : expandLabel"
      @click.stop="emit('toggle')"
    >
      <span data-slot="turn-progress-summary-line" class="flex min-w-0 flex-grow items-center gap-2 truncate">
        <BusyInlineDot v-if="busy" variant="thinking" />
        <span class="flex min-w-0 items-center truncate">
        <span
          data-slot="turn-progress-summary-status"
          :data-shimmer="busy ? '' : undefined"
        >
          {{ statusText }}
        </span>
        </span>
      </span>
      <span data-slot="turn-progress-summary-chevron" aria-hidden="true">
        <Icon name="chevron-down" size="small" />
      </span>
    </button>
  </div>
</template>

<script setup lang="ts">
import { computed } from "vue"
import { useLanguage } from "../runtime/i18n/LanguageContext"
import BusyInlineDot from "../msgpart/tools/shared/BusyInlineDot.vue"
import Icon from "../widget/icon/Icon.vue"

const props = defineProps<{
  expanded: boolean
  /** turn 仍在流式进行中（compact 顶栏始终应保持 busy 态） */
  working: boolean
  isThinking: boolean
  isExecuting: boolean
}>()

const emit = defineEmits<{ toggle: [] }>()

const lang = useLanguage()
const t = (k: string, params?: Record<string, string | number>) => lang.t(k, params)

const expandLabel = computed(() => t("ui.sessionTurn.activitySummary.expand"))
const collapseLabel = computed(() => t("ui.sessionTurn.activitySummary.collapse"))

const busy = computed(() => props.working)

/** 执行中仅展示当前阶段文案；累计统计由 TurnActivitySummaryView 在 turn 结束后展示 */
const statusText = computed(() => {
  if (props.isThinking) return t("ui.sessionTurn.reasoning.thinking")
  if (props.isExecuting) return t("ui.sessionTurn.progress.executing")
  return t("ui.sessionTurn.progress.processing")
})
</script>
