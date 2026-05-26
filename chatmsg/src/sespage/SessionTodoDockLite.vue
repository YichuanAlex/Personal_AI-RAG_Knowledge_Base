<script setup lang="ts">
import { computed, ref, toRef } from "vue"
import type { Todo } from "agt-util/sdk"
import {
  isTodoCompleted,
  normalizeTodoStatus,
  dockProgressTitle,
  executionStepSummary,
} from "../session/sessionTodoUiState"
import { useTodoBatchExecution } from "../session/useTodoBatchExecution"
import { SessionDataContext } from "../session/SessionDataContext"

const props = defineProps<{
  sessionID: string
  todos: Todo[]
}>()

const collapsed = ref(true)
const sessionID = toRef(props, "sessionID")
const todos = toRef(props, "todos")

const batch = useTodoBatchExecution(sessionID, todos)
const {
  showExecuteAll,
  showContinue,
  executeDisabled,
  isCurrentAgentPlan,
  isExecuting,
  isBusy,
  runBatchExecute,
  orchestratorRunning,
  orchestratorProgress,
  cancelOrchestrator,
  onAgentIdle,
} = batch

// 注册编排器 idle 回调到 SessionDataContext，供宿主在 SSE idle 时触发推进
const sessionData = SessionDataContext.use()
if (sessionData.registerOrchestratorIdle) {
  sessionData.registerOrchestratorIdle(onAgentIdle)
}

const progressTitle = computed(() => dockProgressTitle(props.todos))
const activeTodo = computed(() => {
  const inProg = props.todos.find((t) => normalizeTodoStatus(t) === "in_progress")
  if (inProg) return inProg
  return props.todos.find((t) => !isTodoCompleted(t)) ?? props.todos.at(-1)
})

const summary = computed(() => executionStepSummary(props.todos))

/** 最左侧进度标签：如 "待办 0/6" / "执行中 1/6" / "已完成 3/3" */
const badgeText = computed(() => progressTitle.value)

/** Plan 模式：头部标题显示警告文案；非 Plan 模式：显示编排器进度或第一条待办摘要 */
const headerTitle = computed(() => {
  if (isCurrentAgentPlan.value) return "Plan 模式不能执行待办，请切换智能体"
  if (orchestratorRunning.value && orchestratorProgress.value) {
    const { step, total } = orchestratorProgress.value
    return `编排器 ${step}/${total}`
  }
  return activeTodo.value?.content ?? ""
})
const showHeaderExecute = computed(() => showExecuteAll.value || showContinue.value)

defineExpose({ onAgentIdle })
</script>

<template>
  <div v-if="todos.length" class="session-todo-dock-lite">
    <div class="session-todo-dock-lite__header">
      <span
        class="session-todo-dock-lite__badge"
        :data-done="summary.allDone ? '' : undefined"
      >{{ badgeText }}</span>
      <button
        type="button"
        class="session-todo-dock-lite__trigger"
        @click="collapsed = !collapsed"
      >
        <span
          class="session-todo-dock-lite__title"
          :data-warn="isCurrentAgentPlan ? '' : undefined"
        >{{ headerTitle }}</span>
        <span class="session-todo-dock-lite__arrow">{{ collapsed ? "▾" : "▴" }}</span>
      </button>
      <div
          v-if="showHeaderExecute || orchestratorRunning"
          class="session-todo-dock-lite__header-actions"
          @click.stop
          @mousedown.stop
        >
          <button
            v-if="orchestratorRunning"
            type="button"
            class="session-todo-dock-lite__btn session-todo-dock-lite__btn--cancel"
            @click="cancelOrchestrator()"
          >
            取消执行
          </button>
          <button
            v-if="showExecuteAll && !orchestratorRunning"
            type="button"
            class="session-todo-dock-lite__btn session-todo-dock-lite__btn--primary"
            :disabled="executeDisabled || isCurrentAgentPlan"
            @click="runBatchExecute()"
          >
            开始执行
          </button>
          <button
            v-if="showContinue && !orchestratorRunning"
            type="button"
            class="session-todo-dock-lite__btn session-todo-dock-lite__btn--primary"
            :disabled="executeDisabled || isCurrentAgentPlan"
            @click="runBatchExecute()"
          >
            继续执行
          </button>
        </div>
    </div>

    <div v-if="!collapsed" class="session-todo-dock-lite__body">
      <div class="session-todo-dock-lite__list" role="list">
        <div
          v-for="(todo, idx) in todos"
          :key="todo.id || idx"
          role="listitem"
          class="session-todo-dock-lite__item"
          :data-status="normalizeTodoStatus(todo)"
        >
          <span class="session-todo-dock-lite__track" aria-hidden="true">
            <span class="session-todo-dock-lite__node">
              <span class="session-todo-dock-lite__node-dot" />
            </span>
          </span>
          <span
            class="session-todo-dock-lite__text"
            :data-completed="isTodoCompleted(todo) ? '' : undefined"
          >
            {{ todo.content }}
          </span>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.session-todo-dock-lite {
  border: 1px solid var(--border-weak-base, #e5e7eb);
  border-radius: 8px;
  background: color-mix(in srgb, var(--surface-strong, #fff) 92%, var(--background-base) 8%);
  margin-bottom: 6px;
  overflow: hidden;
}

.session-todo-dock-lite__header {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 10px;
}

.session-todo-dock-lite__badge {
  flex-shrink: 0;
  font-size: 12px;
  font-weight: 600;
  padding: 0 8px;
  height: 22px;
  line-height: 22px;
  border-radius: 4px;
  background: #f0f5ff;
  color: #1677ff;
  white-space: nowrap;
}

.session-todo-dock-lite__badge[data-done] {
  background: #f6ffed;
  color: #52c41a;
}

.session-todo-dock-lite__trigger {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 6px;
  border: 0;
  background: transparent;
  padding: 0;
  cursor: pointer;
}

.session-todo-dock-lite__header-actions {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
  margin-left: auto;
}

.session-todo-dock-lite__title {
  font-size: 12px;
  line-height: 18px;
  font-weight: 400;
  color: var(--text-weak, #71717a);
  min-width: 0;
  flex: 1;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.session-todo-dock-lite__title[data-warn] {
  color: #b45309;
  font-weight: 500;
}

.session-todo-dock-lite__arrow {
  font-size: 12px;
  color: var(--text-weak, #71717a);
  flex-shrink: 0;
}

.session-todo-dock-lite__body {
  border-top: 1px solid var(--border-weaker-base, #eef0f2);
}

.session-todo-dock-lite__btn {
  border-radius: 4px;
  padding: 0 10px;
  height: 26px;
  font-size: 12px;
  line-height: 24px;
  cursor: pointer;
  white-space: nowrap;
}

.session-todo-dock-lite__btn:disabled {
  cursor: not-allowed;
  opacity: 0.5;
}

.session-todo-dock-lite__btn--primary {
  border: 1px solid #1677ff;
  background: #1677ff;
  color: #fff;
}

.session-todo-dock-lite__btn--primary:hover:not(:disabled) {
  background: #4096ff;
  border-color: #4096ff;
}

.session-todo-dock-lite__btn--cancel {
  border: 1px solid #ff4d4f;
  background: transparent;
  color: #ff4d4f;
}

.session-todo-dock-lite__btn--cancel:hover {
  background: #fff1f0;
}

.session-todo-dock-lite__list {
  position: relative;
  max-height: 180px;
  overflow: auto;
  padding: 4px 8px 8px;
}

.session-todo-dock-lite__list::before {
  content: "";
  position: absolute;
  left: 15px;
  top: 12px;
  bottom: 12px;
  width: 1px;
  background: #f0f0f0;
  pointer-events: none;
}

.session-todo-dock-lite__item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 3px 0;
  position: relative;
}

.session-todo-dock-lite__item:not(:last-child) {
  border-bottom: 1px dashed #f5f5f5;
}

.session-todo-dock-lite__track {
  width: 16px;
  flex-shrink: 0;
  display: flex;
  justify-content: center;
  position: relative;
  z-index: 1;
}

.session-todo-dock-lite__node {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 12px;
  height: 12px;
  border-radius: 50%;
  box-sizing: border-box;
}

.session-todo-dock-lite__node-dot {
  width: 5px;
  height: 5px;
  border-radius: 50%;
}

.session-todo-dock-lite__item[data-status="pending"] .session-todo-dock-lite__node {
  background: #f5f5f5;
  border: 1px solid #f0f0f0;
}

.session-todo-dock-lite__item[data-status="pending"] .session-todo-dock-lite__node-dot {
  background: #bfbfbf;
}

.session-todo-dock-lite__item[data-status="in_progress"] .session-todo-dock-lite__node {
  background: #fff7e6;
  border: 1px solid #ffe7ba;
}

.session-todo-dock-lite__item[data-status="in_progress"] .session-todo-dock-lite__node-dot {
  background: #fa8c16;
}

.session-todo-dock-lite__item[data-status="completed"] .session-todo-dock-lite__node,
.session-todo-dock-lite__item[data-status="complete"] .session-todo-dock-lite__node,
.session-todo-dock-lite__item[data-status="done"] .session-todo-dock-lite__node {
  background: #f6ffed;
  border: 1px solid #d9f7be;
}

.session-todo-dock-lite__item[data-status="completed"] .session-todo-dock-lite__node-dot,
.session-todo-dock-lite__item[data-status="complete"] .session-todo-dock-lite__node-dot,
.session-todo-dock-lite__item[data-status="done"] .session-todo-dock-lite__node-dot {
  background: #52c41a;
}

.session-todo-dock-lite__text {
  min-width: 0;
  flex: 1;
  font-size: 12px;
  line-height: 18px;
  color: rgba(0, 0, 0, 0.88);
  word-break: break-word;
}

.session-todo-dock-lite__text[data-completed] {
  color: var(--text-weak, #71717a);
  text-decoration: line-through;
}
</style>