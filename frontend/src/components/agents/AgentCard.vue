<script setup lang="ts">
import { computed } from 'vue'
import { Bot, User, Settings, Check } from 'lucide-vue-next'
import { badgeStyle, C } from '@/theme/colors'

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
  sync: []
}>()

const iconComponent = computed(() => (props.kind === 'agent' ? Bot : User))
const badge = computed(() => badgeStyle(props.statusLabel || '可用'))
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
              {{ kindLabel || (kind === 'agent' ? '智能体' : '分身') }}
            </span>
            <div class="h-2.5 w-px" :style="{ background: C.borderStrong }" />
            <!-- 中心页签：已同步徽章 -->
            <template v-if="source === 'center'">
              <div v-if="synced" class="flex items-center gap-1">
                <span
                  class="h-1.5 w-1.5 rounded-full"
                  :style="{ background: '#28C840' }"
                />
                <span class="text-[10px] font-medium" :style="{ color: '#28C840' }">
                  已同步
                </span>
              </div>
              <div v-else class="flex items-center gap-1.5">
                <span
                  class="h-1.5 w-1.5 rounded-full"
                  :style="{ background: badge.color }"
                />
                <span class="text-[10px] font-medium" :style="{ color: badge.color }">
                  未同步
                </span>
              </div>
            </template>
            <!-- 本地页签：来源徽章 -->
            <template v-else>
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
        <button
          class="flex h-6 w-6 items-center justify-center rounded-lg border transition-all hover:bg-black/5"
          :style="{ borderColor: C.border, color: C.textMute }"
          title="管理"
        >
          <Settings :size="12" />
        </button>
        <!-- 中心页签：同步按钮 -->
        <button
          v-if="syncable"
          :disabled="synced || syncing"
          class="inline-flex h-6 items-center gap-1.5 rounded-lg px-2.5 text-[11px] font-medium transition-all"
          :style="
            synced
              ? { background: 'transparent', color: '#28C840', border: `1px solid ${C.border}` }
              : { background: C.text, color: C.onDark }
          "
          @click="emit('sync')"
        >
          <template v-if="syncing">同步中…</template>
          <template v-else-if="synced">
            <Check :size="12" /> 已同步
          </template>
          <template v-else>同步</template>
        </button>
      </div>
    </div>
  </div>
</template>

<style scoped></style>
