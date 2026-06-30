<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ChevronDown, Clock, Pause } from 'lucide-vue-next'
import { C } from '@/theme/colors'
import StatusBadge from '@/components/shared/StatusBadge.vue'
import type { AutomationRunView, AutomationView } from '@/types/automation'
import { listAutomationRuns } from '@/api/automationApi'
import {
  formatNextFireLabel,
  runStatusLabel,
  runTitle,
} from './automationDisplay'
import { lastRunBadgeLabel } from './automationSchedule'
import { resolveAutomationSessionDirectory } from '@/composables/useAutomationFormOptions'
import { useAutomationTrigger } from '@/composables/useAutomationTrigger'
import { sessionDetailPath } from '@/composables/useActiveSessionId'
import { useWorkspaceStore } from '@/stores/workspace'

const props = defineProps<{
  item: AutomationView
  expanded: boolean
}>()

const emit = defineEmits<{
  toggle: []
  detail: [AutomationView]
  triggered: []
}>()

const router = useRouter()
const workspaceStore = useWorkspaceStore()
const { disabled: triggerDisabled, buttonLabel: triggerButtonLabel, trigger } = useAutomationTrigger()

const runs = ref<AutomationRunView[]>([])
const runsLoading = ref(false)

const isActive = computed(() => props.item.enabled)
const nextFireLabel = computed(() => formatNextFireLabel(props.item))
const noNextFire = computed(() => isActive.value && nextFireLabel.value === '无')
const iconComponent = computed(() => (isActive.value ? Clock : Pause))
const iconBg = computed(() => {
  if (!isActive.value || noNextFire.value) return C.panelAlt
  return C.accentSoft
})
const iconColor = computed(() => {
  if (!isActive.value || noNextFire.value) return C.textDim
  return C.accent
})

const workspaceLabel = computed(() => {
  const dir = resolveAutomationSessionDirectory(props.item)
  if (dir) {
    if (dir === workspaceStore.defaultWorkspace) return '默认工作空间'
    const ws = workspaceStore.workspaces.find((w) => w.directory === dir)
    if (ws?.name) return ws.name
    if (dir.startsWith('agent-')) return dir.slice('agent-'.length)
    return dir.split('/').pop() || dir
  }
  if (props.item.scopeLabel) return props.item.scopeLabel
  return props.item.scope || ''
})

const metaLine = computed(() => {
  const parts = [workspaceLabel.value, props.item.agent, props.item.scheduleLabel].filter(Boolean)
  if (props.item.origin === 'yaml') parts.push('物料库')
  else if (props.item.origin === 'conversation') parts.push('对话创建')
  return parts.join(' · ')
})

const hasMoreRuns = computed(() => runs.value.length > 10)
const displayRuns = computed(() => runs.value.slice(0, 10))
const runsTitleLabel = computed(() => (hasMoreRuns.value ? '执行记录-最近10次' : '执行记录'))

const badgeLabel = computed(() => {
  if (!props.item.enabled) return '已暂停'
  return lastRunBadgeLabel(props.item.lastRun)
})

watch(
  () => [props.expanded, props.item.jobKey] as const,
  ([expanded]) => {
    if (expanded) void loadRuns()
    else {
      runs.value = []
    }
  },
  { immediate: true },
)

async function loadRuns() {
  runsLoading.value = true
  try {
    runs.value = await listAutomationRuns(props.item.jobKey, 11)
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '加载执行记录失败')
    runs.value = []
  } finally {
    runsLoading.value = false
  }
}

function openRun(run: AutomationRunView) {
  const directory = resolveAutomationSessionDirectory(props.item)
  if (!run.sessionId || !directory) return
  router.push(sessionDetailPath(run.sessionId, directory, {
    from: 'automation',
    automationTitle: props.item.displayName || props.item.name,
  }))
}

function onRowClick() {
  emit('toggle')
}

function onDetailClick(event: Event) {
  event.stopPropagation()
  emit('detail', props.item)
}

function triggerDirectory(): string {
  return (
    resolveAutomationSessionDirectory(props.item)
    || workspaceStore.activeWorkspace
    || workspaceStore.defaultWorkspace
    || ''
  )
}

async function onTriggerClick(event: Event) {
  event.stopPropagation()
  const directory = triggerDirectory()
  if (!directory) {
    ElMessage.warning('无法解析任务所属工作空间')
    return
  }
  await trigger(props.item.jobKey, directory, () => {
    emit('triggered')
    if (props.expanded) void loadRuns()
  })
}
</script>

<template>
  <div
    class="automation-card"
    :class="{ 'automation-card--expanded': expanded, 'automation-card--paused': !isActive }"
    :style="{ borderColor: C.border, background: C.panel }"
  >
    <div class="automation-card__main" @click="onRowClick">
      <div class="automation-card__icon" :style="{ background: iconBg, color: iconColor }">
        <component :is="iconComponent" :size="16" />
      </div>

      <div class="automation-card__body min-w-0 flex-1">
        <div class="automation-card__title-row">
          <p class="truncate text-sm font-medium" :style="{ color: C.text }">
            {{ item.displayName || item.name }}
          </p>
          <ChevronDown
            :size="14"
            class="shrink-0 transition-transform"
            :class="{ 'rotate-180': expanded }"
            :style="{ color: C.textMute }"
          />
        </div>
        <p class="truncate text-[11px]" :style="{ color: C.textMute }">{{ metaLine }}</p>
      </div>

      <div class="automation-card__right shrink-0" @click.stop>
        <div class="automation-card__actions">
          <p class="next-fire" :style="{ color: C.textDim }">
            下次执行：{{ nextFireLabel }}
          </p>
          <StatusBadge :label="badgeLabel" />
          <button
            type="button"
            class="detail-btn"
            :style="{
              borderColor: C.border,
              color: triggerDisabled ? C.textMute : C.textDim,
              opacity: triggerDisabled ? 0.6 : 1,
            }"
            :disabled="triggerDisabled"
            title="立即触发一次后台执行，不影响定时调度；30 秒内不可重复点击"
            @click="onTriggerClick"
          >
            {{ triggerButtonLabel }}
          </button>
          <button
            type="button"
            class="detail-btn"
            :style="{ borderColor: C.border, color: C.textDim }"
            @click="onDetailClick"
          >
            详情
          </button>
        </div>
      </div>
    </div>

    <div v-if="expanded" class="automation-card__runs" :style="{ borderColor: C.border }">
      <p class="runs-title" :style="{ color: C.textMute }">{{ runsTitleLabel }}</p>
      <div v-if="runsLoading" class="runs-empty" :style="{ color: C.textMute }">加载中…</div>
      <div v-else-if="runs.length === 0" class="runs-empty" :style="{ color: C.textMute }">
        暂无执行记录
      </div>
      <template v-else>
        <button
          v-for="run in displayRuns"
          :key="run.todoId"
          type="button"
          class="run-row"
          :style="{ borderColor: C.border, background: C.panelAlt }"
          @click="openRun(run)"
        >
          <div class="min-w-0 flex-1 text-left">
            <p class="truncate text-[13px]" :style="{ color: C.text }">{{ runTitle(run) }}</p>
            <p v-if="run.summary" class="truncate text-[11px]" :style="{ color: C.textMute }">
              {{ run.summary }}
            </p>
          </div>
          <StatusBadge :label="runStatusLabel(run.status)" />
        </button>
      </template>
    </div>
  </div>
</template>

<style scoped>
.automation-card {
  border: 1px solid;
  border-radius: 24px;
  overflow: hidden;
  transition: box-shadow 0.15s;
}

.automation-card:hover {
  box-shadow: 0 8px 24px rgba(43, 54, 40, 0.06);
}

.automation-card--paused {
  opacity: 0.78;
}

.automation-card__main {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 14px 20px;
  cursor: pointer;
  min-height: 72px;
}

.automation-card__icon {
  display: flex;
  height: 40px;
  width: 40px;
  shrink: 0;
  align-items: center;
  justify-content: center;
  border-radius: 16px;
}

.automation-card__title-row {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

.automation-card__body {
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: 4px;
  min-width: 0;
}

.automation-card__right {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  margin-left: 8px;
}

.automation-card__actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
  flex-wrap: nowrap;
}

.next-fire {
  font-size: 11px;
  line-height: 1.35;
  white-space: nowrap;
  flex-shrink: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
}

.detail-btn {
  border: 1px solid;
  border-radius: 10px;
  padding: 6px 12px;
  font-size: 12px;
  background: transparent;
  cursor: pointer;
}

.detail-btn:hover {
  background: rgba(24, 33, 22, 0.04);
}

.automation-card__runs {
  border-top: 1px solid;
  padding: 12px 20px 16px;
}

.runs-title {
  margin-bottom: 8px;
  font-size: 11px;
  font-weight: 500;
}

.runs-empty {
  padding: 8px 0;
  font-size: 12px;
}

.run-row {
  display: flex;
  width: 100%;
  align-items: center;
  gap: 12px;
  margin-top: 8px;
  border: 1px solid;
  border-radius: 14px;
  padding: 12px 16px;
  cursor: pointer;
  transition: background 0.15s;
}

.run-row:hover {
  filter: brightness(0.98);
}
</style>
