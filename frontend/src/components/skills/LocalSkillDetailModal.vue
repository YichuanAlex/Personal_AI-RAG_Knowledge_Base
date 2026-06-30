<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { Loader2, X } from 'lucide-vue-next'
import { badgeStyle, C } from '@/theme/colors'
import { fetchLocalSkillDetail } from '@/api/localSkillApi'
import type { LocalSkillCardView, LocalSkillDetail, SkillMetadataDetail } from '@/types/localSkill'

const props = defineProps<{
  show: boolean
  skill: LocalSkillCardView | null
}>()

const emit = defineEmits<{
  close: []
}>()

const SHARED_SKILL_SCOPE = '共享技能'

function scopeDisplayLabel(scope: string): string {
  if (scope === SHARED_SKILL_SCOPE) return '个人技能'
  return scope
}

const loading = ref(false)
const error = ref<string | null>(null)
const detail = ref<LocalSkillDetail | null>(null)

const loadedBadge = computed(() =>
  badgeStyle(detail.value?.loaded ? '已加载' : '未加载'),
)

interface MetaRow {
  label: string
  value: string
}

const metadataRows = computed<MetaRow[]>(() => {
  const meta = detail.value?.metadata
  if (!meta) return []
  return buildMetadataRows(meta)
})

function buildMetadataRows(meta: SkillMetadataDetail): MetaRow[] {
  const rows: MetaRow[] = []
  const push = (label: string, value: string | null | undefined) => {
    if (value != null && String(value).trim() !== '') {
      rows.push({ label, value: String(value).trim() })
    }
  }
  const pushList = (label: string, values: string[]) => {
    if (values.length > 0) {
      rows.push({ label, value: values.join('、') })
    }
  }

  push('分类', meta.category)
  push('触发命令', meta.trigger)
  pushList('标签', meta.tags)
  rows.push({ label: '优先级', value: String(meta.priority) })
  push('推荐模型', meta.model)
  push('备选模型', meta.modelFallback)
  pushList('模型能力', meta.modelCapability)
  pushList('依赖 MCP', meta.requiresMcp)
  pushList('依赖技能', meta.requiresSkill)
  rows.push({ label: 'UI 隐藏', value: meta.hidden ? '是' : '否' })
  rows.push({ label: '启用', value: meta.enabled ? '是' : '否' })
  pushList('限定智能体', meta.agents)
  push('版本', meta.version)
  push('系统提示', meta.systemPrompt)
  return rows
}

async function loadDetail() {
  if (!props.skill?.directory) {
    detail.value = null
    error.value = '缺少技能目录'
    return
  }
  loading.value = true
  error.value = null
  detail.value = null
  try {
    detail.value = await fetchLocalSkillDetail(props.skill.directory)
  } catch (e) {
    error.value = e instanceof Error ? e.message : '加载技能详情失败'
  } finally {
    loading.value = false
  }
}

watch(
  () => [props.show, props.skill?.directory] as const,
  ([visible]) => {
    if (visible) {
      void loadDetail()
    } else {
      detail.value = null
      error.value = null
    }
  },
)
</script>

<template>
  <Teleport to="body">
    <div
      v-if="show"
      class="fixed inset-0 z-50 flex items-center justify-center bg-black/30 p-4"
      @click.self="emit('close')"
    >
      <div
        class="flex max-h-[90vh] w-full max-w-2xl flex-col rounded-2xl border shadow-xl"
        :style="{ background: C.panel, borderColor: C.border }"
      >
        <div class="flex items-start justify-between gap-3 border-b px-5 py-4" :style="{ borderColor: C.border }">
          <div class="min-w-0 flex-1">
            <h3 class="m-0 break-words text-[16px] font-semibold leading-snug" :style="{ color: C.text }">
              {{ detail?.name || skill?.name || '技能详情' }}
            </h3>
            <div v-if="detail" class="mt-1.5 flex flex-wrap items-center gap-2 text-[11px]" :style="{ color: C.textMute }">
              <span>{{ scopeDisplayLabel(detail.scope) }}</span>
              <span>·</span>
              <span class="inline-flex items-center gap-1">
                <span class="h-1.5 w-1.5 rounded-full" :style="{ background: loadedBadge.color }" />
                <span :style="{ color: loadedBadge.color }">
                  {{ detail.loaded ? '已加载' : '未加载' }}
                </span>
              </span>
            </div>
          </div>
          <button type="button" class="shrink-0 rounded-lg p-1 hover:bg-black/5" @click="emit('close')">
            <X :size="18" :color="C.textMute" />
          </button>
        </div>

        <div class="flex-1 overflow-y-auto px-5 py-4">
          <div v-if="loading" class="flex h-40 items-center justify-center gap-2 text-[13px]" :style="{ color: C.textMute }">
            <Loader2 :size="16" class="animate-spin" />
            加载中…
          </div>

          <div
            v-else-if="error"
            class="rounded-xl border px-3 py-2 text-[12px]"
            :style="{ borderColor: '#FECACA', background: '#FEF2F2', color: '#991B1B' }"
          >
            {{ error }}
          </div>

          <div v-else-if="detail" class="space-y-4">
            <div>
              <div class="mb-1 text-xs font-medium" :style="{ color: C.textDim }">描述</div>
              <p class="m-0 text-[13px] leading-relaxed" :style="{ color: C.textMute }">
                {{ detail.description || '暂无描述' }}
              </p>
            </div>

            <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
              <div>
                <div class="mb-1 text-xs font-medium" :style="{ color: C.textDim }">来源</div>
                <div class="text-[13px]" :style="{ color: C.text }">{{ scopeDisplayLabel(detail.scope) }}</div>
              </div>
              <div v-if="detail.ownerId">
                <div class="mb-1 text-xs font-medium" :style="{ color: C.textDim }">归属</div>
                <div class="break-all text-[13px]" :style="{ color: C.text }">{{ detail.ownerId }}</div>
              </div>
              <div class="sm:col-span-2">
                <div class="mb-1 text-xs font-medium" :style="{ color: C.textDim }">目录</div>
                <div class="break-all rounded-lg border px-3 py-2 font-mono text-[11px]" :style="{ borderColor: C.border, color: C.textDim, background: C.panelAlt }">
                  {{ detail.directory }}
                </div>
              </div>
            </div>

            <div v-if="detail.usedBy.length > 0">
              <div class="mb-1.5 text-xs font-medium" :style="{ color: C.textDim }">调用方</div>
              <div class="flex flex-wrap gap-1.5">
                <span
                  v-for="user in detail.usedBy"
                  :key="user"
                  class="rounded-md px-2 py-0.5 text-[11px]"
                  :style="{ background: C.panelAlt, color: C.textDim }"
                >
                  {{ user }}
                </span>
              </div>
            </div>

            <div v-if="detail.scenes.length > 0">
              <div class="mb-1.5 text-xs font-medium" :style="{ color: C.textDim }">场景标签</div>
              <div class="flex flex-wrap gap-1.5">
                <span
                  v-for="scene in detail.scenes"
                  :key="scene"
                  class="rounded-md px-2 py-0.5 text-[11px]"
                  :style="{ background: C.panelAlt, color: C.textDim }"
                >
                  {{ scene }}
                </span>
              </div>
            </div>

            <div v-if="metadataRows.length > 0">
              <div class="mb-1.5 text-xs font-medium" :style="{ color: C.textDim }">元数据</div>
              <div class="overflow-hidden rounded-xl border" :style="{ borderColor: C.border }">
                <div
                  v-for="(row, index) in metadataRows"
                  :key="row.label"
                  class="grid grid-cols-[7rem_minmax(0,1fr)] gap-3 px-3 py-2 text-[12px]"
                  :style="{
                    borderTop: index > 0 ? `1px solid ${C.border}` : undefined,
                    background: index % 2 === 0 ? C.panel : C.panelAlt,
                  }"
                >
                  <span class="shrink-0" :style="{ color: C.textMute }">{{ row.label }}</span>
                  <span class="break-words whitespace-pre-wrap" :style="{ color: C.text }">{{ row.value }}</span>
                </div>
              </div>
            </div>

            <div v-if="detail.files.length > 0">
              <div class="mb-1.5 text-xs font-medium" :style="{ color: C.textDim }">附属文件（{{ detail.files.length }}）</div>
              <div class="max-h-32 overflow-y-auto rounded-xl border px-3 py-2" :style="{ borderColor: C.border, background: C.panelAlt }">
                <div
                  v-for="file in detail.files"
                  :key="file"
                  class="break-all font-mono text-[11px] leading-5"
                  :style="{ color: C.textDim }"
                >
                  {{ file }}
                </div>
              </div>
            </div>

            <div v-if="detail.body">
              <div class="mb-1.5 text-xs font-medium" :style="{ color: C.textDim }">正文</div>
              <pre
                class="max-h-72 overflow-y-auto whitespace-pre-wrap break-words rounded-xl border px-3 py-2 font-sans text-[12px] leading-relaxed"
                :style="{ borderColor: C.border, background: C.panelAlt, color: C.text }"
              >{{ detail.body }}</pre>
            </div>
          </div>
        </div>

        <div class="flex justify-end border-t px-5 py-4" :style="{ borderColor: C.border }">
          <button
            type="button"
            class="rounded-xl border px-4 py-2 text-[13px]"
            :style="{ borderColor: C.borderStrong, color: C.textDim }"
            @click="emit('close')"
          >
            关闭
          </button>
        </div>
      </div>
    </div>
  </Teleport>
</template>
