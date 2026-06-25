<script setup lang="ts">
import { computed, watch } from 'vue'
import { X } from 'lucide-vue-next'
import { C } from '@/theme/colors'
import type { MemoryView } from '@/types/memory'
import { createMemory, updateMemory } from '@/api/memoryApi'
import { useMemoryForm } from '@/composables/useMemoryForm'
import { useUserStore } from '@/stores/user'
import { isPortraitType, PORTRAIT_CHAPTERS } from '@/components/memory/memoryMeta'

const props = defineProps<{
  show: boolean
  directory: string
  initial?: MemoryView | null
}>()

const emit = defineEmits<{
  close: []
  saved: [MemoryView]
}>()

const userStore = useUserStore()

const {
  memoryType,
  content,
  portraitChapter,
  saving,
  formError,
  mountLabel,
  durationLabel,
  contentMaxLength,
  typeOptions,
  validate,
} = useMemoryForm(props.initial)

const isEdit = computed(() => !!props.initial?.id)
const readOnly = computed(() => props.initial?.status === 'ARCHIVED')

const title = computed(() => {
  if (readOnly.value) return '记忆详情'
  return isEdit.value ? '编辑记忆' : '创建记忆'
})

watch(() => props.show, (visible) => {
  if (!visible) return
  memoryType.value = props.initial?.memoryType ?? 'PREFERENCE'
  content.value = props.initial?.content ?? ''
  portraitChapter.value = props.initial?.portraitChapter ?? ''
  formError.value = null
})

async function onSubmit() {
  const err = validate()
  if (err) {
    formError.value = err
    return
  }
  saving.value = true
  formError.value = null
  try {
    let saved: MemoryView
    if (isEdit.value && props.initial) {
      saved = await updateMemory({
        id: props.initial.id,
        content: content.value.trim(),
        portraitChapter: isPortraitType(memoryType.value)
          ? portraitChapter.value
          : undefined,
      })
    } else {
      saved = await createMemory({
        directory: props.directory,
        userId: userStore.requireUserId(),
        memoryType: memoryType.value,
        content: content.value.trim(),
        portraitChapter: isPortraitType(memoryType.value)
          ? portraitChapter.value
          : undefined,
      })
    }
    emit('saved', saved)
    emit('close')
  } catch (e) {
    formError.value = e instanceof Error ? e.message : '保存失败'
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <Teleport to="body">
    <div
      v-if="show"
      class="fixed inset-0 z-50 flex items-center justify-center bg-black/30 p-4"
      @click.self="emit('close')"
    >
      <div
        class="flex max-h-[90vh] w-full max-w-lg flex-col rounded-2xl border shadow-xl"
        :style="{ background: C.panel, borderColor: C.border }"
      >
        <div class="flex items-center justify-between border-b px-5 py-4" :style="{ borderColor: C.border }">
          <h3 class="text-[16px] font-semibold" :style="{ color: C.text }">{{ title }}</h3>
          <button type="button" class="rounded-lg p-1 hover:bg-black/5" @click="emit('close')">
            <X :size="18" :color="C.textMute" />
          </button>
        </div>

        <div class="flex-1 overflow-y-auto px-5 py-4 space-y-4">
          <div>
            <label class="mb-1 block text-xs font-medium" :style="{ color: C.textDim }">类型</label>
            <select
              v-model="memoryType"
              class="w-full rounded-lg border px-3 py-2 text-[13px] outline-none"
              :style="{ borderColor: C.border, color: C.text, background: C.panel }"
              :disabled="isEdit || readOnly"
            >
              <option v-for="opt in typeOptions" :key="opt.value" :value="opt.value">
                {{ opt.label }}
              </option>
            </select>
          </div>

          <div class="grid grid-cols-2 gap-3">
            <div>
              <label class="mb-1 block text-xs font-medium" :style="{ color: C.textDim }">挂载</label>
              <div class="rounded-lg border px-3 py-2 text-[13px]" :style="{ borderColor: C.border, color: C.textMute }">
                {{ mountLabel }}
              </div>
            </div>
            <div>
              <label class="mb-1 block text-xs font-medium" :style="{ color: C.textDim }">时效</label>
              <div class="rounded-lg border px-3 py-2 text-[13px]" :style="{ borderColor: C.border, color: C.textMute }">
                {{ durationLabel }}
              </div>
            </div>
          </div>

          <div v-if="isPortraitType(memoryType)">
            <label class="mb-1 block text-xs font-medium" :style="{ color: C.textDim }">画像章节</label>
            <select
              v-model="portraitChapter"
              class="w-full rounded-lg border px-3 py-2 text-[13px] outline-none"
              :style="{ borderColor: C.border, color: C.text, background: C.panel }"
              :disabled="readOnly"
            >
              <option value="">请选择章节</option>
              <option v-for="ch in PORTRAIT_CHAPTERS" :key="ch" :value="ch">{{ ch }}</option>
            </select>
          </div>

          <div>
            <label class="mb-1 block text-xs font-medium" :style="{ color: C.textDim }">内容</label>
            <textarea
              v-model="content"
              rows="6"
              class="w-full resize-none rounded-lg border px-3 py-2 text-[13px] outline-none"
              :style="{ borderColor: C.border, color: C.text, background: C.panel }"
              :maxlength="contentMaxLength"
              :readonly="readOnly"
              placeholder="输入要记住的内容…"
            />
            <div class="mt-1 text-right text-[11px]" :style="{ color: C.textFaint }">
              {{ content.length }} / {{ contentMaxLength }}
            </div>
          </div>

          <p v-if="formError" class="text-[12px]" :style="{ color: C.red }">
            {{ formError }}
          </p>
        </div>

        <div class="flex justify-end gap-2 border-t px-5 py-4" :style="{ borderColor: C.border }">
          <button
            type="button"
            class="rounded-xl border px-4 py-2 text-[13px]"
            :style="{ borderColor: C.borderStrong, color: C.textDim }"
            @click="emit('close')"
          >
            取消
          </button>
          <button
            v-if="!readOnly"
            type="button"
            class="rounded-xl px-4 py-2 text-[13px] font-medium text-white disabled:opacity-50"
            :style="{ background: C.text }"
            :disabled="saving"
            @click="onSubmit"
          >
            {{ saving ? '保存中…' : '保存' }}
          </button>
        </div>
      </div>
    </div>
  </Teleport>
</template>
