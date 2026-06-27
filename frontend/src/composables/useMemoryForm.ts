import { computed, ref, watch } from 'vue'
import type { MemoryTypeEnum, MemoryView } from '@/types/memory'
import {
  isPortraitType,
  isUserLevelType,
  maxContentLength,
  MEMORY_TYPE_OPTIONS,
} from '@/components/memory/memoryMeta'
import { useWorkspaceStore } from '@/stores/workspace'

export function useMemoryForm(initial?: MemoryView | null) {
  const workspaceStore = useWorkspaceStore()
  const memoryType = ref<MemoryTypeEnum>(initial?.memoryType ?? 'PREFERENCE')
  const content = ref(initial?.content ?? '')
  const portraitChapter = ref(initial?.portraitChapter ?? '')
  const saving = ref(false)
  const formError = ref<string | null>(null)

  const isEdit = computed(() => !!initial?.id)
  const readOnly = computed(() => initial?.status === 'ARCHIVED')

  const mountLabel = computed(() => {
    if (isUserLevelType(memoryType.value)) return '全局'
    const dir = workspaceStore.activeWorkspace || workspaceStore.defaultWorkspace
    if (dir === workspaceStore.defaultWorkspace) return '默认工作空间'
    const ws = workspaceStore.workspaces.find(w => w.directory === dir)
    return ws?.name || (dir?.split('/').pop() ?? dir ?? '当前工作空间')
  })

  const durationLabel = computed(() => {
    return memoryType.value === 'PROJECT_JOURNAL' || memoryType.value === 'PROJECT_LESSON'
      ? '短期'
      : '长期'
  })

  const contentMaxLength = computed(() => maxContentLength(memoryType.value))

  watch(memoryType, () => {
    if (!isPortraitType(memoryType.value)) {
      portraitChapter.value = ''
    }
  })

  function validate(): string | null {
    if (!content.value.trim()) return '请填写记忆内容'
    if (isPortraitType(memoryType.value)) {
      if (!portraitChapter.value) return '请选择画像章节'
      if (content.value.trim().length < 20) return '画像章节内容至少 20 字'
    }
    if (content.value.length > contentMaxLength.value) {
      return `内容不能超过 ${contentMaxLength.value} 字`
    }
    return null
  }

  return {
    memoryType,
    content,
    portraitChapter,
    saving,
    formError,
    isEdit,
    readOnly,
    mountLabel,
    durationLabel,
    contentMaxLength,
    typeOptions: MEMORY_TYPE_OPTIONS,
    validate,
  }
}
