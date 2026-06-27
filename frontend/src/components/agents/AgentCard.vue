<script setup lang="ts">
import { computed } from 'vue'
import { Bot, User, Trash2 } from 'lucide-vue-next'
import { C } from '@/theme/colors'

const props = withDefaults(
  defineProps<{
    name: string
    desc: string
    tags?: string[]
    /** 'agent' | 'avatar' */
    kind: 'agent' | 'avatar'
    kindLabel?: string
    statusLabel?: string
    recentActivity?: string
    space?: string
    /** 来源：中心页签 or 本地页签 */
    source?: 'center' | 'local'
    /** 中心页签：是否已同步到本地 */
    synced?: boolean
    /** 本地页签：是否来自中心 */
    syncedFromCenter?: boolean
    /** 是否显示同步按钮（中心页签） */
    syncable?: boolean
    /** 是否正在同步中 */
    syncing?: boolean
  }>(),
  {
    tags: () => [],
    kindLabel: '',
    statusLabel: '',
    recentActivity: '',
    space: '',
    source: 'center',
    synced: false,
    syncedFromCenter: false,
    syncable: false,
    syncing: false,
  },
)

const emit = defineEmits<{
  summon: []
  use: []
  delete: []
}>()

const iconComponent = computed(() => (props.kind === 'agent' ? Bot : User))
const iconStyle = computed(() =>
  props.kind === 'agent'
    ? { background: C.accentSoft, color: C.accent }
    : { background: C.blueSoft, color: C.blue },
)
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
        :style="iconStyle"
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
              {{ kindLabel || (kind === 'agent' ? '智能体' : '分身') }}
            </span>
            <!-- 中心页签：召唤为一次性动作，无已同步/未同步态 -->
            <!-- 本地页签：来源徽章 -->
            <template v-if="source === 'local'">
              <div class="h-2.5 w-px" :style="{ background: C.borderStrong }" />
              <div v-if="syncedFromCenter" class="flex items-center gap-1">
                <span
                  class="h-1.5 w-1.5 rounded-full"
                  :style="{ background: C.accent }"
                />
                <span class="text-[10px] font-medium" :style="{ color: C.accent }">
                  来自中心
                </span>
              </div>
              <div v-else class="flex items-center gap-1">
                <span
                  class="h-1.5 w-1.5 rounded-full"
                  :style="{ background: C.textFaint }"
                />
                <span class="text-[10px] font-medium" :style="{ color: C.textMute }">
                  本地创建
                </span>
              </div>
            </template>
          </div>
        </div>
      </div>
    </div>

    <!-- Description -->
    <p
      class="mb-3 text-[12px] leading-relaxed line-clamp-2"
      :style="{ color: C.textMute }"
    >
      {{ desc || '暂无描述' }}
    </p>

    <!-- Tags -->
    <div v-if="tags.length" class="mb-3 flex flex-wrap gap-1.5">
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
      <div v-if="recentActivity" class="flex items-center justify-between">
        <span class="text-[10px] truncate" :style="{ color: C.textFaint }">
          {{ recentActivity }}
        </span>
      </div>

      <div class="flex items-center justify-end gap-2">
        <!-- 本地页签：删除按钮（仅本地创建项，中心召唤项后端会拒绝） -->
        <button
          v-if="source === 'local'"
          class="flex h-6 w-6 items-center justify-center rounded-lg border transition-all hover:bg-black/5"
          :style="{ borderColor: C.border, color: C.textMute }"
          title="删除"
          @click="emit('delete')"
        >
          <Trash2 :size="12" />
        </button>
        <!-- 中心页签：召唤按钮（一次性动作，可反复召唤，不变成已同步） -->
        <button
          v-if="syncable"
          :disabled="syncing"
          class="inline-flex h-6 items-center gap-1.5 rounded-lg px-2.5 text-[11px] font-medium transition-all"
          :style="{ background: C.text, color: C.onDark }"
          @click="emit('summon')"
        >
          <template v-if="syncing">召唤中…</template>
          <template v-else>召唤</template>
        </button>
        <!-- 本地页签：立即使用（跳会话主页并默认选中该智能体/分身） -->
        <button
          v-else
          class="inline-flex h-6 items-center gap-1.5 rounded-lg px-2.5 text-[11px] font-medium transition-all hover:opacity-90"
          :style="{ background: C.text, color: C.onDark }"
          @click="emit('use')"
        >
          立即使用
        </button>
      </div>
    </div>
  </div>
</template>

<style scoped></style>
