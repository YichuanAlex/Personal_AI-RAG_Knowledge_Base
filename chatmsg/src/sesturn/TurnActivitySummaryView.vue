<template>

  <div

    data-component="turn-activity-summary"

    :data-expanded="expanded ? '' : undefined"

  >

    <button

      type="button"

      data-slot="turn-activity-summary-trigger"

      class="flex w-full cursor-pointer items-center gap-2"

      :aria-expanded="expanded"

      :aria-label="expanded ? collapseLabel : expandLabel"

      @click.stop="emit('toggle')"

    >

      <span data-slot="turn-activity-summary-text" class="min-w-0 flex-grow truncate">

        {{ summaryText }}

      </span>

      <span data-slot="turn-activity-summary-chevron" aria-hidden="true">

        <Icon name="chevron-down" size="small" />

      </span>

    </button>

  </div>

</template>



<script setup lang="ts">

import { computed } from "vue"

import { useLanguage } from "../runtime/i18n/LanguageContext"

import Icon from "../widget/icon/Icon.vue"

import {

  buildTurnActivityStatSegments,

  type TurnActivityStats,

} from "./turnActivitySummary"



const props = defineProps<{

  stats: TurnActivityStats

  expanded: boolean

  /** 中间探测失败次数（如 MCP 端口 bash），仅写入摘要统计 */

  probeFailureCount?: number

}>()



const emit = defineEmits<{ toggle: [] }>()



const lang = useLanguage()

const t = (k: string, params?: Record<string, string | number>) => lang.t(k, params)



const expandLabel = computed(() => t("ui.sessionTurn.activitySummary.expand"))

const collapseLabel = computed(() => t("ui.sessionTurn.activitySummary.collapse"))



const summaryText = computed(() => {

  const segments = buildTurnActivityStatSegments(props.stats, t, {

    probeFailureCount: props.probeFailureCount,

  })



  if (segments.length === 0 && props.stats.reasoningSeconds > 0) {

    segments.push(t("ui.sessionTurn.reasoning.thoughtFor", { seconds: props.stats.reasoningSeconds }))

  }



  return segments.join(t("ui.sessionTurn.contextGroup.separator"))

})

</script>

