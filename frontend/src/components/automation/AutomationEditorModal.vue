<script setup lang="ts">
import { ref, computed, watch, onUnmounted } from 'vue'
import { ElMessage } from 'element-plus'
import { X } from 'lucide-vue-next'
import { C } from '@/theme/colors'
import {
  deleteAutomation,
  enableAutomation,
  triggerAutomation,
  updateYamlAutomation,
  upsertAutomation,
} from '@/api/automationApi'
import { useWorkspaceStore } from '@/stores/workspace'
import {
  DEFAULT_AUTOMATION_AGENT,
  resolveDefaultAutomationAgent,
  scopeToDirectory,
  useAutomationFormOptions,
} from '@/composables/useAutomationFormOptions'
import type { AutomationView } from '@/types/automation'
import AutomationScheduleFields from './AutomationScheduleFields.vue'
import {
  defaultScheduleForm,
  scheduleFormFromView,
  slugifyName,
  toUpsertSchedule,
  validateScheduleForm,
  type ScheduleForm,
} from './automationSchedule'

const workspaceStore = useWorkspaceStore()

const props = defineProps<{
  show: boolean
  mode: 'create' | 'edit'
  initial?: AutomationView | null
}>()

const emit = defineEmits<{
  close: []
  saved: []
}>()

const {
  workspaceOptions,
  agents,
  agentsLoading,
  loadAgents,
  defaultDirectory,
  labelForDirectory,
} = useAutomationFormOptions()

const saving = ref(false)

const TRIGGER_COOLDOWN_MS = 30_000
const triggerCooldownUntil = ref(0)
const triggerTick = ref(0)
let triggerCooldownTimer: ReturnType<typeof setInterval> | null = null

const triggerCooldownRemaining = computed(() => {
  void triggerTick.value
  return Math.max(0, triggerCooldownUntil.value - Date.now())
})

const triggerDisabled = computed(
  () => saving.value || triggerCooldownRemaining.value > 0,
)

const triggerButtonLabel = computed(() => {
  const remainSec = Math.ceil(triggerCooldownRemaining.value / 1000)
  if (remainSec > 0) return `测试运行 (${remainSec}s)`
  return '测试运行'
})

const displayName = ref('')
const name = ref('')
const agent = ref(DEFAULT_AUTOMATION_AGENT)
const prompt = ref('')
const enabled = ref(true)
const selectedDirectory = ref('')
const schedule = ref<ScheduleForm>(defaultScheduleForm())

const title = computed(() => (props.mode === 'create' ? '新建自动化' : '编辑自动化'))
const nameLocked = computed(() => props.mode === 'edit')
const workspaceLocked = computed(() => props.mode === 'edit')
const isYamlJob = computed(() => props.initial?.origin === 'yaml')

watch(() => props.show, (visible) => {
  if (visible) void loadAgents()
})

watch(agents, (list) => {
  if (!props.show || list.length === 0) return
  const names = new Set(list.map(a => a.name))
  if (props.mode === 'create' && !names.has(agent.value)) {
    agent.value = resolveDefaultAutomationAgent(list)
  }
})

function startTriggerCooldown() {
  triggerCooldownUntil.value = Date.now() + TRIGGER_COOLDOWN_MS
  if (triggerCooldownTimer) clearInterval(triggerCooldownTimer)
  triggerCooldownTimer = setInterval(() => {
    triggerTick.value++
    if (triggerCooldownRemaining.value <= 0 && triggerCooldownTimer) {
      clearInterval(triggerCooldownTimer)
      triggerCooldownTimer = null
    }
  }, 1000)
}

onUnmounted(() => {
  if (triggerCooldownTimer) clearInterval(triggerCooldownTimer)
})

function resetForm() {
  if (props.mode === 'edit' && props.initial) {
    displayName.value = props.initial.displayName || props.initial.name
    name.value = props.initial.name
    agent.value = props.initial.agent || DEFAULT_AUTOMATION_AGENT
    prompt.value = props.initial.prompt || ''
    enabled.value = props.initial.enabled
    selectedDirectory.value = scopeToDirectory(props.initial.scope) || defaultDirectory()
    schedule.value = scheduleFormFromView(props.initial)
  } else {
    displayName.value = ''
    name.value = ''
    agent.value = DEFAULT_AUTOMATION_AGENT
    prompt.value = ''
    enabled.value = true
    selectedDirectory.value = defaultDirectory()
    schedule.value = defaultScheduleForm()
  }
}

watch(() => [props.show, props.mode, props.initial?.jobKey] as const, ([show]) => {
  if (show) resetForm()
})

watch(displayName, (val) => {
  if (!nameLocked.value) {
    name.value = slugifyName(val)
  }
})

function handleClose() {
  emit('close')
}

async function handleSave() {
  if (!displayName.value.trim() || !prompt.value.trim()) {
    ElMessage.warning('请填写名称和提示词')
    return
  }
  const scheduleError = validateScheduleForm(schedule.value, {
    allowPastOnce: props.mode === 'edit',
  })
  if (scheduleError) {
    ElMessage.warning(scheduleError)
    return
  }

  if (isYamlJob.value) {
    if (!props.initial?.jobKey) return
    saving.value = true
    try {
      await updateYamlAutomation({
        jobKey: props.initial.jobKey,
        displayName: displayName.value.trim(),
        prompt: prompt.value.trim(),
        enabled: enabled.value,
        ...toUpsertSchedule(schedule.value),
      })
      ElMessage.success('已保存到物料库')
      emit('saved')
      emit('close')
    } catch (e) {
      ElMessage.error(e instanceof Error ? e.message : '保存失败')
    } finally {
      saving.value = false
    }
    return
  }

  if (!selectedDirectory.value.trim()) {
    ElMessage.warning('请选择工作空间')
    return
  }
  if (!agent.value.trim()) {
    ElMessage.warning('请选择执行智能体')
    return
  }
  const jobName = nameLocked.value ? name.value : slugifyName(displayName.value)
  if (!jobName) {
    ElMessage.warning('名称无效')
    return
  }
  saving.value = true
  try {
    await upsertAutomation({
      directory: selectedDirectory.value,
      name: jobName,
      displayName: displayName.value.trim(),
      agent: agent.value.trim() || DEFAULT_AUTOMATION_AGENT,
      prompt: prompt.value.trim(),
      enabled: enabled.value,
      ...toUpsertSchedule(schedule.value),
    })
    if (props.mode === 'create' && selectedDirectory.value !== workspaceStore.activeWorkspace) {
      workspaceStore.setActiveWorkspace(selectedDirectory.value)
    }
    emit('saved')
    emit('close')
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '保存失败')
  } finally {
    saving.value = false
  }
}

async function handleToggleEnabled() {
  if (!props.initial?.jobKey) return
  saving.value = true
  const nextEnabled = !enabled.value
  try {
    await enableAutomation(props.initial.jobKey, nextEnabled, selectedDirectory.value)
    enabled.value = nextEnabled
    ElMessage.success(nextEnabled ? '已恢复运行，将按调度继续触发' : '已暂停，定时触发已停止')
    emit('saved')
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  } finally {
    saving.value = false
  }
}

async function handleTrigger() {
  if (!props.initial?.jobKey || triggerDisabled.value) return
  saving.value = true
  try {
    const todoId = await triggerAutomation(props.initial.jobKey, selectedDirectory.value)
    startTriggerCooldown()
    ElMessage.success(`已提交测试运行（任务 ${todoId}），后台将立即执行一次，${TRIGGER_COOLDOWN_MS / 1000} 秒内不可重复触发`)
    emit('saved')
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '触发失败')
  } finally {
    saving.value = false
  }
}

async function handleDelete() {
  if (!props.initial?.jobKey) return
  if (!window.confirm(`确定删除「${displayName.value}」？`)) return
  saving.value = true
  try {
    await deleteAutomation(props.initial.jobKey, selectedDirectory.value)
    emit('saved')
    emit('close')
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '删除失败')
  } finally {
    saving.value = false
  }
}

function formatDate(ms: number): string {
  if (!ms) return '-'
  return new Date(ms).toLocaleString('zh-CN')
}
</script>

<template>
  <Teleport to="body">
    <Transition name="modal">
      <div
        v-if="show"
        class="fixed inset-0 z-40 flex items-center justify-center bg-black/20 backdrop-blur-sm"
        @click.self="handleClose"
      >
        <div
          class="modal-card flex max-h-[85vh] min-h-0 w-[680px] flex-col overflow-hidden rounded-2xl border shadow-2xl"
          :style="{ borderColor: C.border, background: C.panel }"
          @click.stop
        >
          <div
            class="flex items-center justify-between border-b px-6 py-4"
            :style="{ borderColor: C.border }"
          >
            <div>
              <h3 class="text-lg font-semibold" :style="{ color: C.text }">
                {{ title }}
              </h3>
              <p
                v-if="mode === 'edit' && initial"
                class="mt-1 text-xs"
                :style="{ color: C.textMute }"
              >
                创建于 {{ formatDate(initial.createdAt) }} · 已运行 {{ initial.runCount }} 次
                · {{ enabled ? '运行中' : '已暂停' }}
              </p>
              <p
                v-if="isYamlJob && initial?.yamlPath"
                class="mt-1 text-xs"
                :style="{ color: C.textMute }"
              >
                物料库：{{ initial.yamlPath }} · 保存将直接更新该 yaml 文件
              </p>
            </div>
            <button
              class="rounded-lg p-2 transition-all hover:bg-black/5"
              :style="{ color: C.textMute }"
              @click="handleClose"
            >
              <X :size="16" />
            </button>
          </div>

          <div class="modal-body flex-1 min-h-0 overflow-y-auto px-6 py-5 space-y-4">
            <div>
              <label class="mb-1 block text-xs font-medium" :style="{ color: C.textDim }">名称</label>
              <input
                v-model="displayName"
                class="w-full rounded-xl border px-3 py-2 text-sm outline-none"
                :style="{ borderColor: C.border, background: C.panelAlt, color: C.text }"
                placeholder="例如：每日小说章节"
              />
              <p v-if="name && !nameLocked" class="mt-1 text-[11px]" :style="{ color: C.textMute }">
                标识：{{ name }}
              </p>
            </div>

            <div>
              <label class="mb-1 block text-xs font-medium" :style="{ color: C.textDim }">工作空间</label>
              <ElSelect
                v-model="selectedDirectory"
                class="ep-field"
                popper-class="ep-popper"
                :disabled="workspaceLocked"
              >
                <ElOption
                  v-for="opt in workspaceOptions"
                  :key="opt.directory"
                  :label="opt.label"
                  :value="opt.directory"
                />
              </ElSelect>
              <p v-if="workspaceLocked" class="mt-1 text-[11px]" :style="{ color: C.textMute }">
                编辑时不可更改所属工作空间（{{ labelForDirectory(selectedDirectory) }}）
              </p>
            </div>

            <div>
              <label class="mb-1 block text-xs font-medium" :style="{ color: C.textDim }">执行智能体</label>
              <ElSelect
                v-model="agent"
                class="ep-field"
                popper-class="ep-popper"
                :loading="agentsLoading"
                :disabled="agentsLoading || isYamlJob"
                placeholder="选择智能体"
              >
                <ElOption
                  v-for="opt in agents"
                  :key="opt.name"
                  :label="opt.label"
                  :value="opt.name"
                />
                <ElOption
                  v-if="!agentsLoading && agent && !agents.some(a => a.name === agent)"
                  :label="agent"
                  :value="agent"
                />
              </ElSelect>
            </div>

            <div>
              <label class="mb-1 block text-xs font-medium" :style="{ color: C.textDim }">提示词</label>
              <textarea
                v-model="prompt"
                rows="8"
                class="prompt-area w-full rounded-xl border px-3 py-2 text-sm outline-none resize-y"
                :style="{ borderColor: C.border, background: C.panelAlt, color: C.text }"
                placeholder="定时执行时要完成的任务描述"
              />
            </div>

            <div>
              <label class="mb-2 block text-xs font-medium" :style="{ color: C.textDim }">执行频率</label>
              <AutomationScheduleFields v-model="schedule" />
            </div>
          </div>

          <div
            class="flex items-center justify-between gap-3 border-t px-6 py-4"
            :style="{ borderColor: C.border }"
          >
            <div class="flex gap-2">
              <button
                v-if="mode === 'edit'"
                class="rounded-xl border px-3 py-2 text-xs"
                :style="{ borderColor: C.redSoft, color: C.red }"
                :disabled="saving"
                @click="handleDelete"
              >
                删除
              </button>
              <button
                v-if="mode === 'edit'"
                class="rounded-xl border px-3 py-2 text-xs"
                :style="{
                  borderColor: C.border,
                  color: triggerDisabled ? C.textMute : C.textDim,
                  opacity: triggerDisabled ? 0.6 : 1,
                }"
                :disabled="triggerDisabled"
                title="立即触发一次后台执行，不影响定时调度；30 秒内不可重复点击"
                @click="handleTrigger"
              >
                {{ triggerButtonLabel }}
              </button>
              <button
                v-if="mode === 'edit'"
                class="rounded-xl border px-3 py-2 text-xs"
                :style="{ borderColor: C.border, color: C.textDim }"
                :disabled="saving"
                @click="handleToggleEnabled"
              >
                {{ enabled ? '暂停' : '恢复' }}
              </button>
            </div>
            <div class="flex gap-2">
              <button
                class="rounded-xl border px-4 py-2 text-sm"
                :style="{ borderColor: C.border, color: C.textDim }"
                @click="handleClose"
              >
                取消
              </button>
              <button
                class="rounded-xl px-4 py-2 text-sm text-white"
                :style="{ background: C.text }"
                :disabled="saving"
                @click="handleSave"
              >
                {{ saving ? '保存中…' : '保存' }}
              </button>
            </div>
          </div>
        </div>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.modal-body {
  scrollbar-width: thin;
  scrollbar-color: rgba(24, 33, 22, 0.25) transparent;
}

.modal-body::-webkit-scrollbar {
  width: 6px;
}

.modal-body::-webkit-scrollbar-thumb {
  border-radius: 999px;
  background: rgba(24, 33, 22, 0.2);
}

.prompt-area {
  min-height: 160px;
}

.modal-enter-active,
.modal-leave-active {
  transition: opacity 0.2s ease;
}
.modal-enter-from,
.modal-leave-to {
  opacity: 0;
}
</style>
