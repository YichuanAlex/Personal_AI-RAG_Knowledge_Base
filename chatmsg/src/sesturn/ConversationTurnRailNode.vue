<template>
  <div
    data-component="conversation-turn-rail-node"
    class="conversation-turn-rail-node"
    :data-first="isFirst ? '' : undefined"
    :data-last="isLast ? '' : undefined"
    :data-active="active ? '' : undefined"
  >
    <button
      ref="dotRef"
      type="button"
      data-slot="conversation-turn-rail-dot"
      class="conversation-turn-rail-dot"
      :aria-label="navigateLabel"
      @click="emit('select')"
      @mouseenter="showTooltip"
      @mouseleave="hideTooltip"
      @focus="showTooltip"
      @blur="hideTooltip"
    />
    <Teleport to="body">
      <div
        v-if="tooltipVisible"
        data-slot="conversation-turn-rail-tooltip"
        class="conversation-turn-rail-tooltip-floating"
        role="tooltip"
        :style="tooltipStyle"
      >
        {{ previewText }}
      </div>
    </Teleport>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, shallowRef } from "vue"
import { SessionDataContext } from "../session/SessionDataContext"
import { useLanguage } from "../runtime/i18n/LanguageContext"
import { extractUserTurnPreview } from "./turnRailPreview"

const props = defineProps<{
  messageID: string
  isFirst: boolean
  isLast: boolean
  active?: boolean
}>()

const emit = defineEmits<{ select: [] }>()

const data = SessionDataContext.use()
const lang = useLanguage()
const t = (k: string, params?: Record<string, string | number>) => lang.t(k, params)

const dotRef = ref<HTMLButtonElement | null>(null)
const tooltipVisible = ref(false)
const tooltipStyle = shallowRef<Record<string, string>>({})

const previewText = computed(() =>
  extractUserTurnPreview(props.messageID, data.store, {
    emptyLabel: t("ui.sessionTurn.rail.emptyPreview"),
  }),
)

const navigateLabel = computed(() =>
  t("ui.sessionTurn.rail.navigate", { preview: previewText.value }),
)

function showTooltip() {
  const el = dotRef.value
  if (!el) return
  const rect = el.getBoundingClientRect()
  const margin = 8
  const estimatedWidth = 280
  const placeLeft = rect.right + margin + estimatedWidth > window.innerWidth - margin
  tooltipStyle.value = placeLeft
    ? {
        top: `${rect.top + rect.height / 2}px`,
        right: `${window.innerWidth - rect.left + margin}px`,
        transform: "translateY(-50%)",
      }
    : {
        top: `${rect.top + rect.height / 2}px`,
        left: `${rect.right + margin}px`,
        transform: "translateY(-50%)",
      }
  tooltipVisible.value = true
}

function hideTooltip() {
  tooltipVisible.value = false
}
</script>
