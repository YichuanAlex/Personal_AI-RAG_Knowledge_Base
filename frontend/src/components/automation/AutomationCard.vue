<script setup lang="ts">
import { Play, Pause } from 'lucide-vue-next'
import { computed } from 'vue'
import { C } from '@/theme/colors'
import StatusBadge from '@/components/shared/StatusBadge.vue'
import type { AutomationView } from '@/types/automation'
import { lastRunBadgeLabel } from './automationSchedule'

const props = defineProps<{
  item: AutomationView
}>()

const emit = defineEmits<{
  detail: [AutomationView]
}>()

const isActive = computed(() => props.item.enabled)
const iconComponent = computed(() => isActive.value ? Play : Pause)
const iconBg = computed(() => isActive.value ? C.accentSoft : C.panelAlt)
const iconColor = computed(() => isActive.value ? C.accent : C.textDim)
const subtitle = computed(() => {
  const parts = [props.item.agent, props.item.scheduleLabel]
  if (props.item.origin === 'conversation') parts.push('对话创建')
  return parts.filter(Boolean).join(' · ')
})
const badgeLabel = computed(() => {
  if (!props.item.enabled) return '已暂停'
  return lastRunBadgeLabel(props.item.lastRun)
})
</script>

<template>
  <div
    class="flex items-center gap-4 rounded-[24px] border px-5 py-4 transition-all hover:shadow-sm cursor-pointer"
    :class="{ 'opacity-75': !isActive }"
    :style="{ borderColor: C.border, background: C.panel }"
    @click="emit('detail', item)"
  >
    <div
      class="flex h-10 w-10 shrink-0 items-center justify-center rounded-2xl"
      :style="{ background: iconBg, color: iconColor }"
    >
      <component :is="iconComponent" :size="16" />
    </div>
    <div class="min-w-0 flex-1">
      <p
        class="text-sm font-medium truncate"
        :style="{ color: C.text }"
      >
        {{ item.displayName || item.name }}
      </p>
      <p class="text-[11px] truncate" :style="{ color: C.textMute }">
        {{ subtitle }}
      </p>
    </div>
    <StatusBadge :label="badgeLabel" />
  </div>
</template>

<style scoped></style>
