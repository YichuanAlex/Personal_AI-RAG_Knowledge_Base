<template>
  <!-- 路线 1 后：仅保留变更文件 accordion；操作栏已移至 AssistantTimelineView 回复卡片正下方 -->
  <div v-if="hasDiffs && showDiffs" data-slot="session-turn-summary-section">
    <DiffsAccordionView
      :message-diffs="messageDiffs"
      :store="store"
      :diff-component="diffComponent"
    />
    <button
      v-if="messageDiffs.length > store.diffLimit"
      data-slot="session-turn-accordion-more"
      type="button"
      class="text-xs text-zinc-600 underline"
      @click="showMoreDiffs"
    >
      {{ i18n.t("ui.sessionTurn.diff.showMore", { count: messageDiffs.length - store.diffLimit }) }}
    </button>
  </div>
</template>

<script setup lang="ts">
import type { FileDiff } from "../shared/sdk"
import type { I18nLike } from "../shared/types/i18n"
import DiffsAccordionView from "./DiffsAccordionView.vue"
import { DIFF_BATCH } from "./EffectsModel"
import type { TurnTypes } from "./TurnTypes"

const props = defineProps<{
  i18n: I18nLike
  hasDiffs: boolean
  messageDiffs: FileDiff[]
  store: TurnTypes.LocalStore
  diffComponent: object
  /** 是否显示文件变更 accordion，默认 false */
  showDiffs?: boolean
}>()

function showMoreDiffs() {
  const total = props.messageDiffs.length
  props.store.diffLimit = Math.min(total, props.store.diffLimit + DIFF_BATCH)
}
</script>
