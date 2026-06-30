<script setup lang="ts">
import { computed } from 'vue'
import { Zap } from 'lucide-vue-next'
import { badgeStyle, C } from '@/theme/colors'

const props = defineProps<{
  name: string
  desc: string
  scenes: string[]
  usedBy: string[]
  recent: string
  loaded: boolean
}>()

const loadedBadge = computed(() => badgeStyle(props.loaded ? '已加载' : '未加载'))

const emit = defineEmits<{
  select: []
}>()
</script>

<template>
  <div
    class="flex cursor-pointer flex-col rounded-xl border p-3 transition-all hover:shadow-sm"
    :style="{ borderColor: C.border, background: C.panel }"
    @click="emit('select')"
  >
    <!-- Header: 名称 + 右上角加载状态 -->
    <div class="mb-2 flex items-center gap-2.5">
      <div
        class="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg"
        :style="{ background: C.accentSoft, color: C.accent }"
      >
        <Zap :size="14" />
      </div>
      <div class="min-w-0 flex-1">
        <h3
          class="skill-name m-0 text-[13px] font-semibold leading-snug"
          :title="name"
          :style="{ color: C.text }"
        >
          {{ name }}
        </h3>
      </div>
      <div class="flex shrink-0 items-center gap-1">
        <span
          class="h-1.5 w-1.5 rounded-full"
          :style="{ background: loadedBadge.color }"
        />
        <span
          class="text-[10px] font-medium whitespace-nowrap"
          :style="{ color: loadedBadge.color }"
        >
          {{ loaded ? '已加载' : '未加载' }}
        </span>
      </div>
    </div>

    <!-- Description -->
    <p
      class="mb-2 text-[11px] leading-snug line-clamp-2"
      :style="{ color: C.textMute }"
    >
      {{ desc }}
    </p>

    <!-- Scene tags -->
    <div v-if="scenes.length > 0" class="mb-2 flex flex-wrap gap-1">
      <span
        v-for="scene in scenes"
        :key="scene"
        class="rounded-md px-1.5 py-0.5 text-[10px]"
        :style="{ background: C.panelAlt, color: C.textDim }"
      >
        {{ scene }}
      </span>
    </div>

    <!-- Footer -->
    <div
      class="mt-auto flex flex-col gap-1.5"
      :class="usedBy.length > 0 ? 'border-t pt-2' : 'pt-0.5'"
      :style="usedBy.length > 0 ? { borderColor: C.border } : undefined"
    >
      <span class="truncate text-[10px]" :style="{ color: C.textFaint }">
        {{ recent }}
      </span>

      <div v-if="usedBy.length > 0" class="flex items-start gap-1.5">
        <span class="shrink-0 pt-0.5 text-[10px]" :style="{ color: C.textMute }">调用方</span>
        <div class="flex min-w-0 flex-1 flex-wrap gap-1">
          <span
            v-for="user in usedBy"
            :key="user"
            class="max-w-full truncate rounded-md px-1.5 py-0.5 text-[10px]"
            :title="user"
            :style="{ background: C.panelAlt, color: C.textDim }"
          >
            {{ user }}
          </span>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.skill-name {
  word-break: break-word;
  overflow-wrap: anywhere;
}
</style>
