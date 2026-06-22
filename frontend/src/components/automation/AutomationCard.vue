<script setup lang="ts">
import { Play, Pause } from 'lucide-vue-next'
import { computed } from 'vue'
import { C } from '@/theme/colors'
import StatusBadge from '@/components/shared/StatusBadge.vue'

const props = defineProps<{
  name: string
  trigger: string
  owner: string
  status: string
  result: string
}>()

const isActive = computed(() => props.status === 'active')
const iconComponent = computed(() => isActive.value ? Play : Pause)
const iconBg = computed(() => isActive.value ? C.accentSoft : C.panelAlt)
const iconColor = computed(() => isActive.value ? C.accent : C.textDim)
</script>

<template>
  <div
    class="flex items-center gap-4 rounded-[24px] border px-5 py-4 transition-all hover:shadow-sm"
    :style="{ borderColor: C.border, background: C.panel }"
  >
    <div
      class="flex h-10 w-10 shrink-0 items-center justify-center rounded-2xl"
      :style="{ background: iconBg, color: iconColor }"
    >
      <component :is="iconComponent" :size="16" />
    </div>
    <div class="min-w-0 flex-1">
      <p
        class="text-sm font-medium"
        :style="{ color: C.text }"
      >
        {{ name }}
      </p>
      <p class="text-[11px]" :style="{ color: C.textMute }">
        {{ owner }} · {{ trigger }}
      </p>
    </div>
    <StatusBadge :label="result" />
    <button
      class="rounded-xl border px-3 py-2 text-xs transition-all hover:bg-black/5"
      :style="{ borderColor: C.borderStrong, color: C.textDim, background: C.panelAlt }"
    >
      查看详情
    </button>
  </div>
</template>

<style scoped></style>
