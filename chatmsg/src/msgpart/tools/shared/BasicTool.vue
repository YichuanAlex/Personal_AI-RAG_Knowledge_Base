<template>
  <div data-component="basic-tool" class="basic-tool-root">
    <button
      type="button"
      class="basic-tool-trigger"
      data-component="tool-trigger"
      @click="toggle"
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
        :name="open ? 'chevron-down' : 'chevron-right'"
        size="small"
        class="text-zinc-400 shrink-0 self-center"
        aria-hidden="true"
      />
    </button>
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

const props = withDefaults(
  defineProps<{
    icon: string
    trigger?: TriggerTitle
    hideDetails?: boolean
    defaultOpen?: boolean
    forceOpen?: boolean
    locked?: boolean
    hideCollapseIcon?: boolean
    onSubtitleClick?: () => void
    /** 详情尚未就绪时在触发条上显示整卡横向底色扫光 */
    triggerShimmer?: boolean
  }>(),
  {
    hideDetails: false,
    defaultOpen: false,
    forceOpen: false,
    locked: false,
    hideCollapseIcon: false,
    triggerShimmer: false,
  },
)

const slots = useSlots()
const open = ref(props.defaultOpen ?? false)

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
  if (props.locked && open.value) return
  open.value = !open.value
}
</script>