<template>
  <div
    data-component="basic-tool"
    class="basic-tool-root"
    :data-expanded="showCollapseControl && open ? '' : undefined"
    :data-expandable="showCollapseControl ? '' : undefined"
  >
    <component
      :is="hoverTipActive ? BasicToolHoverTip : 'div'"
      class="basic-tool-trigger-host"
      v-bind="
        hoverTipActive
          ? {
              label: hoverTipLabel,
              title: hoverTipTitle,
              lines: hoverTipLines,
              hint: hoverTipHint,
              disabled: open,
              showDelayMs: 2000,
            }
          : {}
      "
    >
      <div
        :role="showCollapseControl ? 'button' : undefined"
        :tabindex="showCollapseControl && !props.loading ? 0 : undefined"
        class="basic-tool-trigger"
        data-component="tool-trigger"
        :data-loading="props.loading ? '' : undefined"
        :aria-disabled="props.loading ? 'true' : undefined"
        :aria-expanded="showCollapseControl ? open : undefined"
        :aria-label="collapseAriaLabel"
        @click="onTriggerClick"
        @keydown.enter.prevent="onTriggerKeydown"
        @keydown.space.prevent="onTriggerKeydown"
      >
        <div
          data-slot="basic-tool-tool-trigger-content"
          class="flex items-start gap-2 min-w-0 flex-1"
          :data-shimmer="props.triggerShimmer ? '' : undefined"
        >
          <Icon :name="icon" size="small" />
          <div class="min-w-0 flex-1">
            <div
              v-if="isStructured"
              data-slot="basic-tool-tool-info-structured"
              class="flex min-w-0 flex-1 items-start justify-between gap-2"
            >
              <div
                data-slot="basic-tool-tool-info-main"
                class="min-w-0"
                :data-stacked="structured?.stacked ? '' : undefined"
              >
                <span data-slot="basic-tool-tool-title" :class="structured?.titleClass">
                  {{ structured?.title }}
                </span>
                <div
                  v-if="structured?.subtitle || (structured?.args?.length ?? 0) > 0"
                  data-slot="basic-tool-tool-meta"
                  class="min-w-0"
                >
                  <span
                    v-if="structured?.subtitle"
                    data-slot="basic-tool-tool-subtitle"
                    :class="[
                      structured?.subtitleClass,
                      onSubtitleClick ? 'cursor-pointer underline decoration-dotted' : '',
                    ]"
                    @click.stop="onSubtitleClick?.()"
                  >
                    {{ structured?.subtitle }}
                  </span>
                  <span
                    v-for="(arg, i) in structured?.args ?? []"
                    :key="i"
                    data-slot="basic-tool-tool-arg"
                    :class="structured?.argsClass"
                    class="ml-1 text-xs text-zinc-500"
                  >
                    {{ arg }}
                  </span>
                </div>
              </div>
              <div v-if="$slots.action" data-component="tool-action" class="shrink-0 self-center">
                <slot name="action" />
              </div>
            </div>
            <div v-else data-slot="basic-tool-tool-info" class="flex min-w-0 flex-1 items-center gap-2">
              <div class="min-w-0 flex-1">
                <slot name="trigger" />
              </div>
              <div
                v-if="$slots.action"
                data-component="tool-action"
                class="shrink-0 self-center file-preview-toolbar-wrap"
                @click.stop
                @mousedown.stop
              >
                <slot name="action" />
              </div>
            </div>
          </div>
        </div>
        <div data-slot="basic-tool-trigger-tail" class="basic-tool-trigger-tail">
          <span
            v-if="durationLabel"
            data-slot="basic-tool-duration"
            class="shrink-0 text-xs text-zinc-500 tabular-nums"
          >{{ durationLabel }}</span>
          <span
            v-if="showCollapseControl && props.loading"
            data-component="spinner"
            class="basic-tool-spinner"
            aria-hidden="true"
          />
          <span
            v-else
            data-slot="basic-tool-chevron"
            :data-placeholder="showCollapseControl ? undefined : ''"
            aria-hidden="true"
          >
            <Icon v-if="showCollapseControl" name="chevron-down" size="small" />
          </span>
        </div>
      </div>
    </component>
    <div v-if="$slots['streaming-preview']" data-slot="basic-tool-streaming-preview">
      <slot name="streaming-preview" />
    </div>
    <div
      v-if="$slots.persistent && !triggerShimmer"
      data-slot="basic-tool-persistent"
      class="basic-tool-persistent"
    >
      <slot name="persistent" />
    </div>
    <div
      v-if="showCollapseControl && open && !triggerShimmer"
      data-slot="basic-tool-content"
      class="basic-tool-content"
    >
      <slot />
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, useSlots, watch } from "vue"
import Icon from "../../../widget/icon/Icon.vue"
import BasicToolHoverTip from "./BasicToolHoverTip.vue"
import { useI18n } from "../../../widget/context"
import type { TriggerTitle } from "./basic-tool-types"

const props = withDefaults(
  defineProps<{
    icon: string
    trigger?: TriggerTitle
    hideDetails?: boolean
    defaultOpen?: boolean
    forceOpen?: boolean
    locked?: boolean
    hideCollapseIcon?: boolean
    loading?: boolean
    onSubtitleClick?: () => void
    /** 详情尚未就绪时在触发条上显示整卡横向底色扫光 */
    triggerShimmer?: boolean
    /** 无 default 插槽时仍显示展开控件（如 mcp_call 详情区） */
    collapsible?: boolean
    /** 工具耗时（秒），展示在标题行右侧 */
    durationSeconds?: number
    /** loading 从 true→false 时自动收起详情（如 write 流式完成后折叠） */
    autoCollapseWhenLoadingEnds?: boolean
  }>(),
  {
    hideDetails: false,
    defaultOpen: false,
    forceOpen: false,
    locked: false,
    hideCollapseIcon: false,
    loading: false,
    triggerShimmer: false,
    collapsible: false,
    autoCollapseWhenLoadingEnds: false,
  },
)

const { t } = useI18n()
const slots = useSlots()
const open = ref(props.defaultOpen ?? false)

const isStructured = computed(() => Boolean(props.trigger && props.trigger.title))

const structured = computed(() => (isStructured.value ? props.trigger : undefined))

const durationLabel = computed(() => {
  const sec = props.durationSeconds
  if (!sec || sec <= 0) return undefined
  return t("ui.sessionTurn.process.toolDuration", { seconds: sec })
})

const hasSlotContent = computed(() => !!slots.default)

const showCollapseControl = computed(
  () =>
    (props.collapsible || (hasSlotContent.value && !props.hideDetails)) &&
    !props.locked &&
    !props.hideCollapseIcon,
)

const hoverTipTitle = computed(() => structured.value?.tooltipTitle ?? structured.value?.title)

const hoverTipLines = computed(() => {
  const tr = structured.value
  if (!tr) return []
  if (tr.tooltipLines?.length) {
    return tr.tooltipLines.filter((line) => typeof line === "string" && line.trim().length > 0)
  }
  if (tr.tooltip?.trim()) return [tr.tooltip.trim()]
  const parts = [tr.subtitle, ...(tr.args ?? [])].filter(
    (x) => typeof x === "string" && x.length > 0,
  ) as string[]
  return parts
})

const hoverTipActive = computed(() => structured.value?.enableHoverTip === true)

const hoverTipLabel = computed(() =>
  hoverTipActive.value ? t("ui.tool.triggerPreview") : undefined,
)

const hoverTipHint = computed(() => undefined)

const collapseAriaLabel = computed(() => {
  if (!showCollapseControl.value) return undefined
  return open.value ? t("ui.tool.detailCollapse") : t("ui.tool.detailExpand")
})

watch(
  () => props.forceOpen,
  (v) => {
    if (v) open.value = true
  },
  { immediate: true },
)

watch(
  () => props.loading,
  (loading, prevLoading) => {
    if (props.autoCollapseWhenLoadingEnds && prevLoading && !loading) {
      open.value = false
    }
  },
)

function toggle() {
  if (props.loading) return
  if (!showCollapseControl.value) return
  if (props.locked && open.value) return
  open.value = !open.value
}

function onTriggerClick(event: MouseEvent) {
  const target = event.target as HTMLElement | null
  if (target?.closest("[data-component='tool-action']")) return
  toggle()
}

function onTriggerKeydown() {
  toggle()
}
</script>

<style scoped>
.basic-tool-spinner {
  width: 14px;
  height: 14px;
  border: 1.5px solid rgba(161, 161, 170, 0.35);
  border-top-color: rgba(113, 113, 122, 0.95);
  border-radius: 9999px;
  animation: basic-tool-spin 0.9s linear infinite;
  flex-shrink: 0;
}

@keyframes basic-tool-spin {
  from { transform: rotate(0deg); }
  to { transform: rotate(360deg); }
}
</style>