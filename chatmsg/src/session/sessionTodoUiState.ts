import { reactive } from "vue"
import type { Todo, ToolPart } from "../shared/sdk"
import type { SessionDataStore } from "./SessionDataContext"

/** GET /session/:id/todo 轮询缓存（SSE 推送失败时的 DB/磁盘兜底） */
const persistedTodosBySession = reactive<Record<string, Todo[]>>({})

const STATUS_PRIORITY: Record<string, number> = {
  pending: 0,
  in_progress: 1,
  completed: 2,
  complete: 2,
  done: 2,
  cancelled: -1,
}

export function normalizeTodoStatus(todo: Todo): string {
  return typeof todo.status === "string" ? todo.status.toLowerCase() : "pending"
}

export function isTodoCompleted(todo: Todo): boolean {
  const s = normalizeTodoStatus(todo)
  return s === "completed" || s === "complete" || s === "done"
}

export function setPersistedSessionTodos(sessionID: string, todos: Todo[]): void {
  if (!sessionID) return
  persistedTodosBySession[sessionID] = todos.map((t) => ({ ...t }))
}

export function getPersistedSessionTodos(sessionID: string): Todo[] | undefined {
  const list = persistedTodosBySession[sessionID]
  return list?.length ? list : undefined
}

function statusPriority(todo: Todo): number {
  return STATUS_PRIORITY[normalizeTodoStatus(todo)] ?? 0
}

function normalizeTodoContent(content: unknown): string {
  return typeof content === "string" ? content.trim() : ""
}

/** SSE 实时数据与 DB 轮询数据对齐：按 id 匹配，取进度更高的状态（禁止跨条目内容模糊匹配） */
export function reconcileTodoLists(primary: Todo[], secondary: Todo[]): Todo[] {
  if (!secondary.length) return primary
  if (!primary.length) return secondary
  const byId = new Map<string, Todo>()
  for (const t of secondary) {
    if (t?.id) byId.set(t.id, t)
  }
  return primary.map((todo) => {
    const other = todo.id ? byId.get(todo.id) : undefined
    if (!other) return todo
    const pri = statusPriority(todo)
    const otherPri = statusPriority(other)
    if (otherPri > pri) {
      return { ...todo, status: other.status }
    }
    return todo
  })
}

/**
 * UI 唯一待办数据源：SSE store.todo + DB 轮询 reconcile。
 * fallback 仅用于会话冷启动、尚无 SSE/DB 数据时从消息流读取 Plan 列表。
 */
export function getSessionTodosForUi(
  store: Pick<SessionDataStore, "todo">,
  sessionID: string,
  fallback: Todo[] = [],
): Todo[] {
  if (!sessionID) return fallback
  const todoBucket = store.todo ?? {}
  const hasSseEntry = Object.prototype.hasOwnProperty.call(todoBucket, sessionID)
  const fromSse = hasSseEntry ? todoBucket[sessionID] : undefined
  const fromDb = getPersistedSessionTodos(sessionID) ?? []

  // SSE 已推送空列表：会话内全部 completed 后 15s 整表物理删除，忽略过期 DB 轮询缓存
  if (hasSseEntry && fromSse!.length === 0) return []

  const sseList = fromSse ?? []
  const merged = reconcileTodoLists(sseList, fromDb)
  return merged.length > 0 ? merged : fallback
}

/** @deprecated 使用 getSessionTodosForUi */
export function getLiveSessionTodos(
  store: Pick<SessionDataStore, "todo">,
  sessionID: string,
  fallback: Todo[] = [],
): Todo[] {
  return getSessionTodosForUi(store, sessionID, fallback)
}

/** Plan 待办清单（需用户确认后批量执行） */
export function isPlanSourceTodoList(todos: Todo[]): boolean {
  if (todos.some((t) => t.source === "plan")) return true
  if (todos.some((t) => t.source === "skill")) return false
  return false
}

/**
 * 批量执行期：仅由 todo 真实状态 + 会话 busy 判定（不用前端抢先置 executingTodos）。
 * 用于 Dock 展开、隐藏时间线 todo_add、过渡语等。
 */
export function isBatchExecutionActive(
  store: Pick<SessionDataStore, "todo" | "session_status"> & { orchestratorState?: string },
  sessionID: string,
): boolean {
  if (!sessionID) return false
  // 编排器 RUNNING 时视为执行活跃期（避免两条之间 idle 闪灭）
  if (store.orchestratorState === "RUNNING") return true
  const status = store.session_status[sessionID]
  if (!status || status.type === "idle") return false
  const todos = getSessionTodosForUi(store, sessionID)
  if (!todos.length) return false
  return !executionStepSummary(todos).allDone
}

/** SSE 推送空列表：全部 completed 后 15s 整表物理删除 */
export function isSessionTodoSseCleared(
  store: Pick<SessionDataStore, "todo">,
  sessionID: string,
): boolean {
  if (!sessionID) return false
  const todoBucket = store.todo ?? {}
  return (
    Object.prototype.hasOwnProperty.call(todoBucket, sessionID) &&
    (todoBucket[sessionID]?.length ?? 0) === 0
  )
}

/** 全部待办 completed 但 session 仍 busy：最终报告生成阶段 */
export function isTodoFinalReportPhase(
  store: Pick<SessionDataStore, "todo" | "session_status">,
  sessionID: string,
): boolean {
  if (!sessionID) return false
  const status = store.session_status[sessionID]
  if (!status || status.type === "idle") return false
  const todos = getSessionTodosForUi(store, sessionID)
  return todos.length > 0 && executionStepSummary(todos).allDone
}

/** synthetic turn 过渡行是否应隐藏（批量执行已结束） */
export function shouldHideTodoTransitionLine(
  store: Pick<SessionDataStore, "todo" | "session_status">,
  sessionID: string,
): boolean {
  if (!sessionID) return false
  if (isSessionTodoSseCleared(store, sessionID)) return true
  const todos = getSessionTodosForUi(store, sessionID)
  if (!todos.length) return false
  if (!executionStepSummary(todos).allDone) return false
  return !isTodoFinalReportPhase(store, sessionID)
}

/** 过渡行是否处于活跃进度展示期（含最终报告阶段） */
export function isTodoTransitionProgressActive(
  store: Pick<SessionDataStore, "todo" | "session_status">,
  sessionID: string,
): boolean {
  return isBatchExecutionActive(store, sessionID) || isTodoFinalReportPhase(store, sessionID)
}

export function executionStepSummary(todos: Todo[]): {
  completed: number
  total: number
  /** 仅当存在 in_progress 时为 1-based 步号；否则为 0 */
  currentStep: number
  inProgressIndex: number
  inProgressCount: number
  active?: Todo
  hasInProgress: boolean
  allDone: boolean
} {
  const total = todos.length
  let completed = 0
  let inProgressIndex = -1
  let inProgressCount = 0
  let active: Todo | undefined
  for (let i = 0; i < todos.length; i++) {
    const t = todos[i]
    if (isTodoCompleted(t)) completed++
    else if (normalizeTodoStatus(t) === "in_progress") {
      inProgressCount++
      // 仅取第一条 in_progress，避免并发状态抖动时步号被后续条目“跳跃覆盖”
      if (inProgressIndex < 0) {
        inProgressIndex = i
        active = t
      }
    }
  }
  if (inProgressIndex < 0) active = todos.find((t) => !isTodoCompleted(t))
  const allDone = total > 0 && completed >= total
  const currentStep = allDone ? total : inProgressIndex >= 0 ? inProgressIndex + 1 : 0
  return {
    completed,
    total,
    currentStep,
    inProgressIndex,
    inProgressCount,
    active: allDone ? todos[total - 1] : active,
    hasInProgress: inProgressIndex >= 0,
    allDone,
  }
}

/** Dock 左侧紧凑步数标签：2/5、3/3（不含「执行中」等前缀） */
export function dockBadgeText(todos: Todo[]): string {
  const { completed, total, currentStep, hasInProgress, inProgressCount, allDone } = executionStepSummary(todos)
  if (allDone) return `${total}/${total}`
  if (inProgressCount > 1) return `${completed + 1}/${total}`
  if (hasInProgress) return `${currentStep}/${total}`
  if (completed > 0) return `${completed}/${total}`
  return `0/${total}`
}

/** Plan 模式下 Dock 折叠标题：禁止展示「当前执行项」语义 */
export const PLAN_MODE_DOCK_BLOCKED_TITLE = "Plan 模式下，任务无法执行"

/** Dock 主标题：展示当前待办正文（截断），而非泛化步数文案 */
export function dockHeaderTitle(todos: Todo[], maxLen = 48): string {
  const { allDone, active } = executionStepSummary(todos)
  if (allDone) {
    return truncateTodoContent(active?.content, maxLen) || "全部完成"
  }
  const inProg = todos.find((t) => normalizeTodoStatus(t) === "in_progress")
  const next =
    inProg ??
    todos.find((t) => !isTodoCompleted(t) && normalizeTodoStatus(t) !== "cancelled")
  return truncateTodoContent(next?.content, maxLen) || "待办列表"
}

/** Plan 智能体下 Dock 主标题：仅展示规划态提示，不暴露第一条待办正文。 */
export function dockHeaderTitleForView(
  todos: Todo[],
  options?: { isPlanAgent?: boolean; maxLen?: number },
): string {
  if (options?.isPlanAgent) {
    return PLAN_MODE_DOCK_BLOCKED_TITLE
  }
  return dockHeaderTitle(todos, options?.maxLen)
}

/** @deprecated 保留兼容；新 UI 请用 dockBadgeText + dockHeaderTitle */
export function dockProgressTitle(
  todos: Todo[],
): string {
  const { completed, total, currentStep, hasInProgress, inProgressCount, allDone } = executionStepSummary(todos)
  if (allDone) return `已完成 ${total}/${total}`
  if (inProgressCount > 1) return `执行中同步 ${completed + 1}/${total}`
  if (hasInProgress) return `执行中 ${currentStep}/${total}`
  if (completed > 0) return `待续 ${completed}/${total}`
  return `待办 ${completed}/${total}`
}

export function truncateTodoContent(content: unknown, max = 36): string {
  const text = typeof content === "string" ? content.trim() : ""
  if (!text) return ""
  return text.length <= max ? text : `${text.slice(0, max)}…`
}

export function todosFromTodowritePart(part: ToolPart): Todo[] {
  const state = part.state as {
    metadata?: { todos?: unknown }
    input?: { todos?: unknown }
  } | undefined
  const meta = state?.metadata?.todos
  if (Array.isArray(meta)) return meta.map((x) => ({ ...(x as Todo) }))
  const inputTodos = state?.input?.todos
  if (Array.isArray(inputTodos)) return inputTodos.map((x) => ({ ...(x as Todo) }))
  return []
}

export function areAllTodosDone(todos: Todo[]): boolean {
  return allTodosCompletedInList(todos)
}

function allTodosCompletedInList(todos: Todo[]): boolean {
  if (todos.length === 0) return false
  return todos.every((t) => {
    const s = normalizeTodoStatus(t)
    return isTodoCompleted(t) || s === "cancelled"
  })
}

function isPlanTodowritePart(part: ToolPart, todos: Todo[]): boolean {
  const state = part.state as { metadata?: Record<string, unknown> } | undefined
  return (
    todos.some((t) => t.source === "plan") ||
    state?.metadata?.agent === "plan"
  )
}

export function latestTodowritePartKey(store: SessionDataStore, sessionID: string): string | undefined {
  if (!sessionID) return undefined
  let bestKey = ""
  let bestScore = -1
  const msgs = store.message[sessionID] ?? []
  const persisted = persistedTodosBySession[sessionID]
  const executionDone = persisted?.length ? allTodosCompletedInList(persisted) : false
  for (const msg of msgs) {
    const parts = store.part[msg.id] ?? []
    for (const p of parts) {
      if (p?.type !== "tool") continue
      const tp = p as ToolPart
      if (tp.tool !== "todo_add" || tp.state?.status === "error") continue
      const todos = todosFromTodowritePart(tp)
      const isPlan = isPlanTodowritePart(tp, todos)
      if (executionDone && !isPlan) continue
      const score = todos.length * 10 + (isPlan ? 1000 : 0)
      if (score >= bestScore) {
        bestScore = score
        bestKey = `${msg.id}:${tp.id}`
      }
    }
  }
  return bestKey || undefined
}

export function shouldShowTodosToolInTimeline(
  store: SessionDataStore,
  sessionID: string,
  messageID: string,
  partID: string,
  part?: ToolPart,
): boolean {
  if (part?.tool === "todo_add" && todosFromTodowritePart(part).length === 0) return false
  if (!sessionID) return true
  if (!messageID || !partID) return true

  if (part?.tool === "todo_add") {
    const live = getSessionTodosForUi(store, sessionID)
    if (live.length > 0) return false
    const partTodos = todosFromTodowritePart(part)
    if (partTodos.length > 0 && isPlanTodowritePart(part, partTodos)) return false
  }

  const todos = part ? todosFromTodowritePart(part) : []
  const persisted = persistedTodosBySession[sessionID]
  const executionDone = persisted?.length
    ? allTodosCompletedInList(persisted)
    : todos.length > 0 && allTodosCompletedInList(todos)
  if (executionDone && part && todos.length > 0 && !isPlanTodowritePart(part, todos)) {
    return false
  }
  const latest = latestTodowritePartKey(store, sessionID)
  return latest === `${messageID}:${partID}`
}

export function shouldShowTodosToolPart(
  store: SessionDataStore,
  sessionID: string,
  messageID: string,
  part: ToolPart,
): boolean {
  if (part.tool !== "todo_add") return true
  return shouldShowTodosToolInTimeline(store, sessionID, messageID, part.id, part)
}

/** 时间线 todo_add 卡片：消息内列表与 DB 缓存 reconcile */
export function resolveSessionTodosForUi(sessionID: string, fromMessages: Todo[]): Todo[] {
  if (!sessionID) return fromMessages
  const fromDb = getPersistedSessionTodos(sessionID) ?? []
  if (!fromDb.length) return fromMessages
  return reconcileTodoLists(fromMessages, fromDb)
}