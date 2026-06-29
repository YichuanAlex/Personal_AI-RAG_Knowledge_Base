<script setup lang="ts">
import { computed } from 'vue'
import { Download, ExternalLink, Link2, Loader2 } from 'lucide-vue-next'
import { C } from '@/theme/colors'
import type { WincodeSkillItem } from '@/types/wincodeSkill'

const props = defineProps<{
  item: WincodeSkillItem
  bound?: boolean
  bindingLabels?: string[]
  installing?: boolean
}>()

const emit = defineEmits<{
  install: [item: WincodeSkillItem]
}>()

const iconLetter = computed(() => {
  const name = props.item.name?.trim() || props.item.code?.trim() || 'W'
  return name[0]?.toUpperCase() ?? 'W'
})

const actionButtonStyle = computed(() => {
  if (props.installing) {
    return {
      background: C.panelAlt,
      color: C.textMute,
      border: `1px solid ${C.border}`,
    }
  }
  if (props.bound) {
    return {
      background: C.panel,
      color: C.accentStrong,
      border: `1px solid ${C.accent}`,
    }
  }
  return {
    background: C.accent,
    color: C.onDark,
    border: `1px solid ${C.accent}`,
  }
})

function handleInstall() {
  if (props.installing) return
  emit('install', props.item)
}
</script>

<template>
  <div
    class="flex flex-col rounded-2xl border p-4 transition-all hover:shadow-sm"
    :style="{ borderColor: C.border, background: C.panel }"
  >
    <div class="mb-3 flex items-start gap-3">
      <div
        class="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl text-[13px] font-semibold"
        :style="{ background: C.accentSoft, color: C.accent }"
      >
        {{ iconLetter }}
      </div>
      <div class="min-w-0 flex-1">
        <div class="flex items-start justify-between gap-2">
          <div class="min-w-0">
            <h3
              class="truncate text-[14px] font-semibold"
              :style="{ color: C.text }"
              :title="item.name"
            >
              {{ item.name }}
            </h3>
            <p
              class="mt-0.5 truncate text-[11px]"
              :style="{ color: C.textFaint }"
              :title="item.code"
            >
              {{ item.code }}
            </p>
          </div>
          <div class="flex shrink-0 flex-col items-end gap-1">
            <span
              class="rounded-md px-1.5 py-0.5 text-[10px] font-medium"
              :style="{ background: '#EEF2FF', color: '#4338CA' }"
            >
              WinCode
            </span>
            <span
              v-if="bound"
              class="rounded-md px-1.5 py-0.5 text-[10px] font-medium"
              :style="{ background: C.accentSoft, color: C.accentStrong }"
            >
              已绑定
            </span>
          </div>
        </div>
      </div>
    </div>

    <p
      class="mb-3 min-h-[2.5rem] text-[12px] leading-relaxed line-clamp-2"
      :style="{ color: C.textMute }"
    >
      {{ item.description || '暂无描述' }}
    </p>

    <div class="mb-3 flex flex-wrap gap-1.5">
      <span
        class="rounded-md px-1.5 py-0.5 text-[10px]"
        :style="{ background: C.panelAlt, color: C.textDim }"
      >
        WinCode 技能仓库
      </span>
      <span
        class="rounded-md px-1.5 py-0.5 text-[10px]"
        :style="{ background: C.panelAlt, color: C.textDim }"
      >
        {{ item.defaultBranch || 'master' }}
      </span>
      <span
        v-if="item.project"
        class="rounded-md px-1.5 py-0.5 text-[10px]"
        :style="{ background: C.panelAlt, color: C.textDim }"
      >
        {{ item.project }}
      </span>
    </div>

    <div
      v-if="bound && (bindingLabels?.length ?? 0) > 0"
      class="mb-3 flex items-start gap-1.5"
    >
      <span class="shrink-0 pt-0.5 text-[10px]" :style="{ color: C.textMute }">已绑定到</span>
      <div class="flex min-w-0 flex-1 flex-wrap gap-1">
        <span
          v-for="label in bindingLabels"
          :key="label"
          class="max-w-full truncate rounded-md px-1.5 py-0.5 text-[10px]"
          :title="label"
          :style="{ background: C.accentSoft, color: C.accentStrong }"
        >
          {{ label }}
        </span>
      </div>
    </div>

    <div
      class="mt-auto flex items-center justify-between gap-2 border-t pt-3"
      :style="{ borderColor: C.border }"
    >
      <a
        v-if="item.webUrl"
        :href="item.webUrl"
        target="_blank"
        rel="noopener noreferrer"
        class="inline-flex cursor-pointer items-center gap-1 text-[11px] transition-opacity duration-200 hover:opacity-80"
        :style="{ color: C.textDim }"
        @click.stop
      >
        <ExternalLink :size="12" />
        TFS
      </a>
      <span v-else class="text-[11px]" :style="{ color: C.textFaint }">WinCode 资源池</span>

      <button
        class="inline-flex h-7 cursor-pointer items-center gap-1.5 rounded-lg px-3 text-[11px] font-medium transition-all duration-200 hover:opacity-90 disabled:cursor-not-allowed disabled:opacity-60"
        :style="actionButtonStyle"
        :disabled="installing"
        @click="handleInstall"
      >
        <Loader2 v-if="installing" :size="12" class="animate-spin" />
        <Link2 v-else-if="bound" :size="12" />
        <Download v-else :size="12" />
        {{ installing ? '安装中…' : bound ? '继续绑定' : '安装' }}
      </button>
    </div>
  </div>
</template>

<style scoped></style>
