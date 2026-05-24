<template>
  <BasicTool
    v-if="showInTimeline && todosList.length > 0"
    icon="checklist"
    :hide-details="props.hideDetails"
    :hide-collapse-icon="true"
    :default-open="props.defaultOpen ?? true"
    :force-open="props.forceOpen"
    :locked="props.locked"
    :trigger="{
      title: t('ui.tool.todos'),
      subtitle: subtitle,
      subtitleClass: subtitleClass,
    }"
  >
    <div v-if="todosList.length" data-component="todos" class="todo-timeline-panel">
      <div v-if="showBatchActions" class="todo-timeline-panel__batch">
        <button
          v-if="!isCurrentAgentPlan"
          type="button"
          :disabled="executeDisabled"
          class="todo-timeline-btn todo-timeline-btn--primary"
          @click.stop="executeAllPending"
        >
          开始执行
        </button>
        <div v-if="isCurrentAgentPlan" class="todo-timeline-panel__hint todo-timeline-panel__hint--warn">
          Plan 模式不能执行待办，请切智能体
        </div>
      </div>

      <div class="todo-timeline" role="list">
        <div
          v-for="(todo, i) in todosList"
          :key="i"
          data-slot="todo-readonly-row"
          role="listitem"
          class="todo-timeline-item"
          :data-status="normalizeStatus(todo)"
          :aria-label="statusLabel(todo)"
        >
          <div class="todo-timeline-item__track" aria-hidden="true">
            <span class="todo-timeline-item__node">
              <span class="todo-timeline-item__node-dot" />
            </span>
          </div>

          <div
            data-slot="message-part-todo-content"
            class="todo-timeline-item__content"
            :data-completed="isCompleted(todo) ? 'completed' : undefined"
          >
            {{ todo.content }}
          </div>
        </div>
      </div>

      <div v-if="!isPlanSource" class="todo-timeline-panel__hint">
        待办将自动执行，无需手动确认。
      </div>
      <div v-if="isPlanSource && !data.executeTodo" class="todo-timeline-panel__hint">
        当前页面未绑定待办执行回调，仅支持查看。
      </div>
    </div>
  </BasicTool>
</template>

<script setup lang="ts">
import { computed, ref } from "vue"
import type { Todo, ToolPart } from "agt-util/sdk"
import { SessionDataContext } from "../../../session/SessionDataContext"
import {
  isTodoCompleted,
  normalizeTodoStatus,
  resolveSessionTodosForUi,
  shouldShowTodosToolInTimeline,
  isBatchExecutionActive,
  todosFromTodowritePart,
} from "../../../session/sessionTodoUiState"
import BasicTool from "../shared/BasicTool.vue"
import { useI18n } from "../../../widget/context"
import type { ToolProps } from "../../registry/ToolRegistry"
import { isToolResultFailed } from "../shared/toolResultError"

const props = defineProps<ToolProps>()
const data = SessionDataContext.use()

const { t } = useI18n()
const executingIndex = ref<number | null>(null)

function isCompleted(t: Todo): boolean {
  return isTodoCompleted(t)
}

const sessionID = computed(() =>
  typeof props.metadata?.sessionID === "string" ? props.metadata.sessionID : "",
)

const toolFailed = computed(() => isToolResultFailed(props.status, props.output))

const rawTodos = computed((): Todo[] => {
  // 即使工具返回 error（如 Plan 模式守卫），仍从 input 提取 todos，
  // 让卡片能渲染 + "开始执行"按钮能显示
  const meta = props.metadata?.todos
  if (Array.isArray(meta)) return meta.map((x) => ({ ...x }))
  const inputTodos = (props.input as { todos?: Todo[] }).todos
  if (Array.isArray(inputTodos)) return inputTodos.map((x) => ({ ...x }))
  return []
})

const todosList = computed((): Todo[] => {
  const sid = sessionID.value
  if (!sid) return rawTodos.value
  return resolveSessionTodosForUi(sid, rawTodos.value)
})

const subtitle = computed(() => {
  const list = todosList.value
  if (list.length === 0) return ""
  return `${list.filter((x) => isCompleted(x)).length}/${list.length}`
})

const subtitleClass = computed(() => "")

const isPlanMode = computed(() => {
  const raw = props.metadata?.agent
  return typeof raw === "string" && raw.toLowerCase() === "plan"
})

/** 待办来源是否为 plan 模式产出（需要用户确认后才执行） */
const isPlanSource = computed(() => {
  // 优先检查每条 todo 的 source 字段；若全部无 source，则回退到 agent metadata 判断
  const anyPlanSource = todosList.value.some((t) => t.source === "plan")
  if (anyPlanSource) return true
  const anySkillSource = todosList.value.some((t) => t.source === "skill")
  if (anySkillSource) return false
  // 旧数据无 source 字段时，回退到 agent 判断
  return isPlanMode.value
})

function isPending(t: Todo): boolean {
  return normalizeStatus(t) === "pending"
}

function normalizeStatus(todo: Todo): string {
  return normalizeTodoStatus(todo)
}

function statusLabel(todo: Todo): string {
  const s = normalizeStatus(todo)
  if (s === "completed" || s === "complete" || s === "done") return "已完成"
  if (s === "in_progress") return "执行中"
  return "未执行"
}

const showBatchActions = computed(() => false)

const showInTimeline = computed(() => {
  if (props.tool !== "todo_add") return true
  const sid = sessionID.value
  // 待办执行中：隐藏会话区卡片，Dock 承担进度展示
  if (sid && isBatchExecutionActive(data.store, sid)) return false
  const messageID = typeof props.metadata?.messageID === "string" ? props.metadata.messageID : ""
  const partID = typeof props.metadata?.partID === "string" ? props.metadata.partID : ""
  const stub: ToolPart = {
    id: partID,
    type: "tool",
    tool: "todo_add",
    messageID,
    sessionID: sid,
    state: {
      status: props.status ?? "completed",
      input: props.input,
      metadata: props.metadata,
    },
  } as ToolPart
  return shouldShowTodosToolInTimeline(data.store, sid, messageID, partID, stub)
})

const executeDisabled = computed(() => executingIndex.value !== null)

/** 当前输入区选中的智能体是否为 Plan（Plan 禁止执行待办） */
const isCurrentAgentPlan = computed(() => {
  const name = data.getCurrentAgentName?.() ?? ""
  return name.toLowerCase() === "plan"
})

function executeAllPending() {
  if (!sessionID.value || !data.executeTodo) return
  if (executeDisabled.value) return
  const pendingTodos = todosList.value.filter((x) => isPending(x))
  if (pendingTodos.length === 0) return

  const sid = sessionID.value!
  const executeTodo = data.executeTodo
  data.requestScrollToBottom?.()

  const combinedContent =
    "请逐一执行以下待办项：\n" +
    pendingTodos
      .map((t, i) => {
        const content = typeof t.content === "string" ? t.content.trim() : ""
        return `${i + 1}. ${content}`
      })
      .join("\n")

  const firstIdx = todosList.value.findIndex((t) => t === pendingTodos[0])
  if (firstIdx >= 0) executingIndex.value = firstIdx

  void (async () => {
    try {
      await executeTodo({
        sessionID: sid,
        todo: { content: combinedContent, status: "pending" } as Todo,
        index: firstIdx >= 0 ? firstIdx : 0,
        sourceTool: props.tool,
        executeAll: true,
      })
    } finally {
      executingIndex.value = null
    }
  })()
}
</script>

<style scoped>
:deep(.todo-trigger-subtitle--warn) {
  color: #b45309;
}

.todo-timeline-panel {
  --todo-blue: #1677ff;
  --todo-blue-hover: #4096ff;
  --todo-line: #f0f0f0;
  --todo-text: rgba(0, 0, 0, 0.88);
  --todo-text-secondary: rgba(0, 0, 0, 0.45);

  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 0 2px 2px;
}

.todo-timeline-panel__batch {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 6px;
  margin-bottom: 2px;
}

.todo-timeline-panel__hint {
  padding: 0 2px;
  font-size: 12px;
  color: var(--todo-text-secondary);
}

.todo-timeline-panel__hint--muted {
  color: rgba(0, 0, 0, 0.35);
}

.todo-timeline-panel__hint--warn {
  color: #b45309;
  font-weight: 500;
}

.todo-timeline {
  position: relative;
  max-height: 300px;
  overflow-y: auto;
}

.todo-timeline::before {
  content: "";
  position: absolute;
  left: 8px;
  top: 14px;
  bottom: 14px;
  width: 1px;
  background: var(--todo-line);
  pointer-events: none;
}

.todo-timeline-item {
  display: grid;
  grid-template-columns: 18px minmax(0, 1fr);
  column-gap: 8px;
  align-items: center;
  padding: 4px 0;
  position: relative;
  min-height: 28px;
}

.todo-timeline-item:not(:last-child) {
  border-bottom: 1px dashed #f0f0f0;
}

.todo-timeline-item__track {
  display: flex;
  justify-content: center;
  align-self: center;
  position: relative;
  z-index: 1;
}

.todo-timeline-item__node {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 14px;
  height: 14px;
  border-radius: 50%;
  box-sizing: border-box;
}

.todo-timeline-item__node-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
}

.todo-timeline-item[data-status="pending"] .todo-timeline-item__node {
  background: #f5f5f5;
  border: 1px solid #f0f0f0;
}

.todo-timeline-item[data-status="pending"] .todo-timeline-item__node-dot {
  background: #bfbfbf;
}

.todo-timeline-item[data-status="in_progress"] .todo-timeline-item__node {
  background: #fff7e6;
  border: 1px solid #ffe7ba;
}

.todo-timeline-item[data-status="in_progress"] .todo-timeline-item__node-dot {
  background: #fa8c16;
}

.todo-timeline-item[data-status="completed"] .todo-timeline-item__node,
.todo-timeline-item[data-status="complete"] .todo-timeline-item__node,
.todo-timeline-item[data-status="done"] .todo-timeline-item__node {
  background: #f6ffed;
  border: 1px solid #d9f7be;
}

.todo-timeline-item[data-status="completed"] .todo-timeline-item__node-dot,
.todo-timeline-item[data-status="complete"] .todo-timeline-item__node-dot,
.todo-timeline-item[data-status="done"] .todo-timeline-item__node-dot {
  background: #52c41a;
}

.todo-timeline-item__content {
  min-width: 0;
  font-size: 13px;
  line-height: 18px;
  color: var(--todo-text);
  word-break: break-word;
}

.todo-timeline-item__content[data-completed="completed"] {
  color: var(--todo-text-secondary);
  text-decoration: line-through;
}

.todo-timeline-btn {
  border-radius: 4px;
  padding: 0 8px;
  height: 22px;
  font-size: 12px;
  line-height: 20px;
  font-weight: 400;
  cursor: pointer;
  white-space: nowrap;
  box-sizing: border-box;
  transition:
    border-color 0.15s ease,
    color 0.15s ease,
    background-color 0.15s ease,
    box-shadow 0.15s ease;
}

.todo-timeline-btn:disabled {
  cursor: not-allowed;
  opacity: 0.5;
}

.todo-timeline-btn--outline {
  border: 1px solid var(--todo-blue);
  background: #fff;
  color: var(--todo-blue);
  box-shadow: 0 1px 0 rgba(0, 0, 0, 0.02);
}

.todo-timeline-btn--outline:hover:not(:disabled) {
  border-color: var(--todo-blue-hover);
  color: var(--todo-blue-hover);
}

.todo-timeline-btn--primary {
  border: 1px solid var(--todo-blue);
  background: var(--todo-blue);
  color: #fff;
  box-shadow: 0 2px 0 rgba(5, 145, 255, 0.1);
}

.todo-timeline-btn--primary:hover:not(:disabled) {
  background: var(--todo-blue-hover);
  border-color: var(--todo-blue-hover);
}
</style>
