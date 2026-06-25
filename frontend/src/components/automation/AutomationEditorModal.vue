<script setup lang="ts">
import { ref, computed, watch, onUnmounted } from 'vue'
import { X } from 'lucide-vue-next'
import { C } from '@/theme/colors'
import {
  deleteAutomation,
  enableAutomation,
  triggerAutomation,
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
import {
  defaultScheduleForm,
  defaultOnceAtMs,
  scheduleFormFromView,
  slugifyName,
  toDatetimeLocalValue,
  toUpsertSchedule,
  validateOnceAtMs,
  parseDatetimeLocalValue,
  type ScheduleForm,
  type ScheduleMode,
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
const actionError = ref<string | null>(null)
const actionInfo = ref<string | null>(null)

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

const onceDatetimeMin = computed(() => toDatetimeLocalValue(Date.now()))

const onceAtLocal = computed({
  get: () => toDatetimeLocalValue(schedule.value.onceAtMs),
  set: (value: string) => {
    schedule.value.onceAtMs = parseDatetimeLocalValue(value)
  },
})

const title = computed(() => (props.mode === 'create' ? '新建自动化' : '编辑自动化'))
const nameLocked = computed(() => props.mode === 'edit')
const workspaceLocked = computed(() => props.mode === 'edit')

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
  actionError.value = null
  actionInfo.value = null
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

/** 仅用户点击频率 Tab 时补默认值；勿在 resetForm 加载编辑数据时触发 */
function setScheduleMode(mode: ScheduleMode) {
  if (schedule.value.mode === mode) return
  schedule.value.mode = mode
  if (mode === 'once' && (schedule.value.onceAtMs == null || !Number.isFinite(schedule.value.onceAtMs))) {
    schedule.value.onceAtMs = defaultOnceAtMs()
  }
}

function handleClose() {
  emit('close')
}

async function handleSave() {
  if (!displayName.value.trim() || !prompt.value.trim()) {
    actionError.value = '请填写名称和提示词'
    return
  }
  if (!selectedDirectory.value.trim()) {
    actionError.value = '请选择工作空间'
    return
  }
  if (!agent.value.trim()) {
    actionError.value = '请选择执行智能体'
    return
  }
  const onceError = schedule.value.mode === 'once'
    ? validateOnceAtMs(schedule.value.onceAtMs, {
        allowPast: props.mode === 'edit',
      })
    : null
  if (onceError) {
    actionError.value = onceError
    return
  }
  const jobName = nameLocked.value ? name.value : slugifyName(displayName.value)
  if (!jobName) {
    actionError.value = '名称无效'
    return
  }
  saving.value = true
  actionError.value = null
  actionInfo.value = null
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
    actionError.value = e instanceof Error ? e.message : '保存失败'
  } finally {
    saving.value = false
  }
}

async function handleToggleEnabled() {
  if (!props.initial?.jobKey) return
  saving.value = true
  actionError.value = null
  actionInfo.value = null
  const nextEnabled = !enabled.value
  try {
    await enableAutomation(props.initial.jobKey, nextEnabled, selectedDirectory.value)
    enabled.value = nextEnabled
    actionInfo.value = nextEnabled ? '已恢复运行，将按调度继续触发' : '已暂停，定时触发已停止'
    emit('saved')
  } catch (e) {
    actionError.value = e instanceof Error ? e.message : '操作失败'
  } finally {
    saving.value = false
  }
}

async function handleTrigger() {
  if (!props.initial?.jobKey || triggerDisabled.value) return
  saving.value = true
  actionError.value = null
  actionInfo.value = null
  try {
    const todoId = await triggerAutomation(props.initial.jobKey, selectedDirectory.value)
    startTriggerCooldown()
    actionInfo.value = `已提交测试运行（任务 ${todoId}），后台将立即执行一次，${TRIGGER_COOLDOWN_MS / 1000} 秒内不可重复触发`
    emit('saved')
  } catch (e) {
    actionError.value = e instanceof Error ? e.message : '触发失败'
  } finally {
    saving.value = false
  }
}

async function handleDelete() {
  if (!props.initial?.jobKey) return
  if (!window.confirm(`确定删除「${displayName.value}」？`)) return
  saving.value = true
  actionError.value = null
  actionInfo.value = null
  try {
    await deleteAutomation(props.initial.jobKey, selectedDirectory.value)
    emit('saved')
    emit('close')
  } catch (e) {
    actionError.value = e instanceof Error ? e.message : '删除失败'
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
          class="modal-card flex max-h-[85vh] w-[680px] flex-col overflow-hidden rounded-2xl border shadow-2xl"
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
            </div>
            <button
              class="rounded-lg p-2 transition-all hover:bg-black/5"
              :style="{ color: C.textMute }"
              @click="handleClose"
            >
              <X :size="16" />
            </button>
          </div>

          <div class="flex-1 overflow-y-auto px-6 py-5 space-y-4">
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
              <select
                v-model="selectedDirectory"
                class="w-full rounded-xl border px-3 py-2 text-sm outline-none"
                :disabled="workspaceLocked"
                :style="{
                  borderColor: C.border,
                  background: workspaceLocked ? C.panelAlt : C.panel,
                  color: workspaceLocked ? C.textMute : C.text,
                  opacity: workspaceLocked ? 0.85 : 1,
                }"
              >
                <option
                  v-for="opt in workspaceOptions"
                  :key="opt.directory"
                  :value="opt.directory"
                >
                  {{ opt.label }}
                </option>
              </select>
              <p v-if="workspaceLocked" class="mt-1 text-[11px]" :style="{ color: C.textMute }">
                编辑时不可更改所属工作空间（{{ labelForDirectory(selectedDirectory) }}）
              </p>
            </div>

            <div>
              <label class="mb-1 block text-xs font-medium" :style="{ color: C.textDim }">执行智能体</label>
              <select
                v-model="agent"
                class="w-full rounded-xl border px-3 py-2 text-sm outline-none"
                :disabled="agentsLoading"
                :style="{ borderColor: C.border, background: C.panelAlt, color: C.text }"
              >
                <option v-if="agentsLoading" value="">加载中…</option>
                <option
                  v-for="opt in agents"
                  :key="opt.name"
                  :value="opt.name"
                >
                  {{ opt.label }}
                </option>
                <option
                  v-if="!agentsLoading && agent && !agents.some(a => a.name === agent)"
                  :value="agent"
                >
                  {{ agent }}
                </option>
              </select>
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
              <div class="mb-3 flex gap-2">
                <button
                  v-for="opt in ([
                    { id: 'cron', label: '每天' },
                    { id: 'interval', label: '按间隔' },
                    { id: 'once', label: '单次' },
                  ] as const)"
                  :key="opt.id"
                  class="rounded-xl px-3 py-1.5 text-xs border transition-all"
                  :style="{
                    borderColor: schedule.mode === opt.id ? C.accent : C.border,
                    background: schedule.mode === opt.id ? C.accentSoft : C.panelAlt,
                    color: schedule.mode === opt.id ? C.accentStrong : C.textDim,
                  }"
                  @click="setScheduleMode(opt.id)"
                >
                  {{ opt.label }}
                </button>
              </div>

              <div v-if="schedule.mode === 'cron'" class="flex items-center gap-2">
                <input
                  v-model.number="schedule.hour"
                  type="number"
                  min="0"
                  max="23"
                  class="w-20 rounded-xl border px-3 py-2 text-sm"
                  :style="{ borderColor: C.border, background: C.panelAlt, color: C.text }"
                >
                <span class="text-sm" :style="{ color: C.textMute }">:</span>
                <input
                  v-model.number="schedule.minute"
                  type="number"
                  min="0"
                  max="59"
                  class="w-20 rounded-xl border px-3 py-2 text-sm"
                  :style="{ borderColor: C.border, background: C.panelAlt, color: C.text }"
                >
                <span class="text-sm" :style="{ color: C.textMute }">每天执行</span>
              </div>

              <div v-else-if="schedule.mode === 'interval'" class="flex items-center gap-2">
                <span class="text-sm" :style="{ color: C.textMute }">每</span>
                <input
                  v-model.number="schedule.intervalMinutes"
                  type="number"
                  min="1"
                  class="w-24 rounded-xl border px-3 py-2 text-sm"
                  :style="{ borderColor: C.border, background: C.panelAlt, color: C.text }"
                >
                <span class="text-sm" :style="{ color: C.textMute }">分钟</span>
              </div>

              <div v-else class="flex flex-col gap-1">
                <input
                  v-model="onceAtLocal"
                  type="datetime-local"
                  class="rounded-xl border px-3 py-2 text-sm"
                  :min="onceDatetimeMin"
                  :style="{ borderColor: C.border, background: C.panelAlt, color: C.text }"
                >
                <p class="text-[11px]" :style="{ color: C.textMute }">
                  执行时间须不早于当前时间
                </p>
              </div>
            </div>

            <p v-if="actionInfo" class="rounded-xl px-3 py-2 text-xs" :style="{ background: C.accentSoft, color: C.accentStrong }">
              {{ actionInfo }}
            </p>
            <p v-if="actionError" class="text-xs" :style="{ color: C.red }">
              {{ actionError }}
            </p>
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
