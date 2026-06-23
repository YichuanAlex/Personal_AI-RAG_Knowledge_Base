<script setup lang="ts">
import { computed } from 'vue'
import { Bot, User, ArrowUpRight, Settings } from 'lucide-vue-next'
import { badgeStyle, C } from '@/theme/colors'
import type { AgentTab } from '@/stores/shell'

const props = defineProps<{
  name: string
  desc: string
  tags: string[]
  kind: AgentTab
  kindLabel: string
  statusLabel: string
  recentActivity: string
  space: string
  model?: string
  tone?: string
}>()

const iconComponent = computed(() => props.kind === 'executors' ? Bot : User)
const badge = computed(() => badgeStyle(props.statusLabel))
</script>

<template>
  <div
    class="flex flex-col rounded-2xl border p-4 transition-all hover:shadow-sm"
    :style="{ borderColor: C.border, background: C.panel }"
  >
    <!-- Header: icon + name + kind badge + status -->
    <div class="mb-3 flex items-center gap-3">
      <div
        class="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl"
        :style="{ background: C.accentSoft, color: C.accent }"
      >
        <component :is="iconComponent" :size="16" />
      </div>
      <div class="min-w-0 flex-1">
        <div class="flex items-center justify-between gap-2">
          <h3
            class="truncate text-[14px] font-semibold"
            :style="{ color: C.text }"
          >
            {{ name }}
          </h3>
          <div class="flex shrink-0 items-center gap-2">
            <span class="text-[10px]" :style="{ color: C.textMute }">
              {{ kindLabel }}
            </span>
            <div class="h-2.5 w-px" :style="{ background: C.borderStrong }" />
            <div class="flex items-center gap-1.5">
              <span
                class="h-1.5 w-1.5 rounded-full"
                :style="{ background: badge.color }"
              />
              <span
                class="text-[10px] font-medium"
                :style="{ color: badge.color }"
              >
                {{ statusLabel }}
              </span>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- Description -->
    <p
      class="mb-3 text-[12px] leading-relaxed line-clamp-2"
      :style="{ color: C.textMute }"
    >
      {{ desc }}
    </p>

    <!-- Tags -->
    <div class="mb-3 flex flex-wrap gap-1.5">
      <span
        v-for="tag in tags"
        :key="tag"
        class="rounded-md px-1.5 py-0.5 text-[10px]"
        :style="{ background: C.panelAlt, color: C.textDim }"
      >
        {{ tag }}
      </span>
    </div>

    <!-- Footer -->
    <div
      class="mt-auto flex flex-col gap-2.5 border-t pt-3"
      :style="{ borderColor: C.border }"
    >
      <div class="flex items-center justify-between">
        <span class="text-[10px] truncate" :style="{ color: C.textFaint }">
          {{ recentActivity }}
        </span>
      </div>

      <div class="flex items-center justify-between">
        <button
          class="group flex items-center gap-1 text-[11px] font-medium transition-all hover:opacity-80"
          :style="{ color: C.textDim }"
        >
          数字空间
          <span
            class="ml-1 rounded-md bg-black/5 px-1.5 py-0.5 text-[10px] group-hover:bg-black/10"
          >
            {{ space }}
          </span>
          <ArrowUpRight :size="12" class="ml-0.5 opacity-50" />
        </button>

        <div class="flex items-center gap-2">
          <button
            class="flex h-6 w-6 items-center justify-center rounded-lg border transition-all hover:bg-black/5"
            :style="{ borderColor: C.border, color: C.textMute }"
            title="管理"
          >
            <Settings :size="12" />
          </button>
          <button
            class="inline-flex h-6 items-center gap-1.5 rounded-lg px-2.5 text-[11px] font-medium transition-all hover:opacity-90"
            :style="{ background: C.text, color: '#fff' }"
          >
            调用
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped></style>
