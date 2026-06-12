<template>
  <div
    data-component="turn-activity-band"
    :data-busy="busy ? '' : undefined"
    :data-expanded="expanded ? '' : undefined"
  >
    <button
      type="button"
      data-slot="turn-activity-band-trigger"
      class="flex w-full cursor-pointer items-center gap-2"
      :aria-expanded="expanded"
      @click.stop="expanded = !expanded"
    >
      <span data-slot="turn-activity-band-summary" class="flex min-w-0 flex-grow items-center gap-1.5">
        <template v-for="(item, i) in summaryItems" :key="i">
          <span v-if="i > 0" data-slot="turn-activity-band-sep" class="text-text-weaker">·</span>
          <span class="inline-flex min-w-0 items-center gap-1">
            <span data-slot="turn-activity-band-icon"><Icon :name="item.icon" size="small" /></span>
            <span
              data-slot="turn-activity-band-text"
              :data-shimmer="busy && i === summaryItems.length - 1 ? '' : undefined"
            >{{ item.text }}</span>
          </span>
        </template>
      </span>
      <span data-slot="turn-activity-band-chevron" aria-hidden="true">
        <Icon name="chevron-down" size="small" />
      </span>
    </button>
    <div v-if="expanded" data-slot="turn-activity-band-content" class="space-y-1">
      <TimelineEntryRenderer
        v-for="g in groups"
        :key="g.key"
        :entry="g"
        :final-text-part-i-d="finalTextPartID"
        :working="working"
        :latest-assistant-message-i-d="latestAssistantMessageID"
        :tool-default-open="false"
        :compact-reasoning="compactReasoning"
      />
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, withDefaults } from "vue"
import { useLanguage } from "../runtime/i18n/LanguageContext"
import Icon from "../widget/icon/Icon.vue"
import TimelineEntryRenderer from "./TimelineEntryRenderer.vue"
import {
  buildActivityBandSummaryItems,
  isActivityBandBusy,
  type TurnTranslator,
} from "./turnActivityBand"
import type { TimelineGroupEntry } from "./TimelineGroupEntriesView"
import type { ContextToolPart } from "./PartUtils"

const props = withDefaults(
  defineProps<{
    groups: TimelineGroupEntry[]
    working: boolean
    latestAssistantMessageID: string
    isLastTimelineEntry?: boolean
    finalTextPartID?: string
    compactReasoning?: boolean
  }>(),
  {
    compactReasoning: false,
  },
)

const lang = useLanguage()
const t = (k: string, params?: Record<string, string | number>) => lang.t(k, params)

const expanded = ref(false)

const summaryItems = computed(() =>
  buildActivityBandSummaryItems(props.groups, t as TurnTranslator),
)

function isGroupBusy(parts: { part: ContextToolPart }[]): boolean {
  return parts.some((x) => {
    const state = (x.part as { state?: { status?: string } }).state
    return state?.status === "pending" || state?.status === "running"
  })
}

const busy = computed(() =>
  isActivityBandBusy(props.groups, {
    working: props.working,
    isGroupBusy,
    isGroupAllTerminal: (parts) =>
      parts.every((x) => {
        const st = (x.part as { state?: { status?: string } }).state?.status
        return st === "completed" || st === "error"
      }),
  }) || (props.working && props.isLastTimelineEntry === true),
)
</script>
