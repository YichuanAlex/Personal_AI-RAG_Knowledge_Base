<template>
  <div
    data-component="basic-tool"
    class="basic-tool-root"
    :data-has-error="resolvedErrorMessage ? '' : undefined"
  >
    <div
      class="basic-tool-trigger-wrap"
      :class="{ 'basic-tool-trigger-wrap--error': Boolean(resolvedErrorMessage) }"
    >
    <button
      type="button"
      class="basic-tool-trigger"
      data-component="tool-trigger"
      @click="toggle"
      :aria-disabled="props.loading ? 'true' : undefined"
      :aria-describedby="resolvedErrorMessage ? errorTooltipId : undefined"
    >
      <div
        data-slot="basic-tool-tool-trigger-content"
        class="flex items-start gap-2 min-w-0 flex-1"
        :data-shimmer="props.triggerShimmer ? '' : undefined"
      >
        <Icon :name="icon" size="small" />
        <div class="min-w-0 flex-1">
          <div v-if="isStructured" data-slot="basic-tool-tool-info-structured" class="flex min-w-0 flex-1 items-start justify-between gap-2">
            <div data-slot="basic-tool-tool-info-main" class="min-w-0">
              <span data-slot="basic-tool-tool-title" :class="structured?.titleClass">{{ structured?.title }}</span>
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
      <Icon
        v-if="hasSlotContent && !hideDetails && !locked && !hideCollapseIcon"
        v-show="!props.loading"
        :name="open ? 'chevron-down' : 'chevron-right'"
        size="small"
        class="text-zinc-400 shrink-0 self-center"
        aria-hidden="true"
      />
      <span
        v-if="hasSlotContent && !hideDetails && !hideCollapseIcon && props.loading"
        data-component="spinner"
        class="basic-tool-spinner"
        aria-hidden="true"
      />
    </button>
    <div
      v-if="resolvedErrorMessage"
      :id="errorTooltipId"
      data-slot="basic-tool-error-popover"
      class="basic-tool-error-popover"
      role="tooltip"
    >
      {{ resolvedErrorMessage }}
    </div>
    </div>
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
      v-if="hasSlotContent && !hideDetails && open && !triggerShimmer"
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
import type { TriggerTitle } from "./basic-tool-types"
import { parseToolResultError } from "./toolResultError"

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
    /** 失败时悬停展示的错误详情 */
    errorMessage?: string
    status?: string
    output?: string
  }>(),
  {
    hideDetails: false,
    defaultOpen: false,
    forceOpen: false,
    locked: false,
    hideCollapseIcon: false,
    loading: false,
    triggerShimmer: false,
  },
)

const slots = useSlots()
const open = ref(props.defaultOpen ?? false)
const errorTooltipId = `basic-tool-error-${Math.random().toString(36).slice(2, 9)}`

const resolvedErrorMessage = computed(() => {
  const explicit = props.errorMessage?.trim()
  if (explicit) return explicit
  const embedded = parseToolResultError(props.output)
  if (embedded) return embedded
  if (props.status === "error") {
    const out = props.output?.trim()
    if (out) return out
  }
  return undefined
})

const isStructured = computed(() => Boolean(props.trigger && props.trigger.title))

const structured = computed(() => (isStructured.value ? props.trigger : undefined))

const hasSlotContent = computed(() => !!slots.default)

watch(
  () => props.forceOpen,
  (v) => {
    if (v) open.value = true
  },
  { immediate: true },
)

function toggle() {
  if (props.loading) return
  if (props.locked && open.value) return
  open.value = !open.value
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