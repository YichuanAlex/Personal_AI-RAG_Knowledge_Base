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

function todoListIdSet(list: Todo[]): Set<string> {
  return new Set(list.filter((t) => t.id).map((t) => t.id!))
}

function todoListContentSignature(list: Todo[]): string {
  return list.map((t) => `${t.id ?? ""}:${normalizeTodoContent(t.content)}`).join("|")
}

function todoListsHaveIdOverlap(a: Todo[], b: Todo[]): boolean {
  const aIds = todoListIdSet(a)
  return [...todoListIdSet(b)].some((id) => aIds.has(id))
}

/**
 * 消息流 todo_add 仍为 pending，但 DB/SSE 同 id 批次已全部 completed：
 * 属于未随执行进度更新的快照，不得再驱动 Dock（否则 3/3→0/3、旧标题闪现）。
 */
export function isStaleMessageStreamTodoSnapshot(
  messageTodos: Todo[],
  sessionID: string,
  completedBaseline?: Todo[],
): boolean {
  if (!messageTodos.length || !sessionID) return false
  const baseline = completedBaseline ?? getPersistedSessionTodos(sessionID)
  if (!baseline?.length || !allTodosCompletedInList(baseline)) return false
  if (!todoListsHaveIdOverlap(baseline, messageTodos)) return false
  return messageTodos.some((t) => !isTodoCompleted(t))
}

/**
 * 消息流 todo_add 已写入新 Plan 列表，但 SSE store.todo 仍为上一轮数据时，优先采用消息流。
 * 执行中（in_progress）且 id 有交集时仍走 SSE reconcile，避免覆盖实时进度。
 */
export function shouldPreferMessageStreamTodoList(sseList: Todo[], messageList: Todo[]): boolean {
  if (!messageList.length) return false
  if (!sseList.length) return true

  const overlap = todoListsHaveIdOverlap(sseList, messageList)
  const msgIsPlan = isPlanSourceTodoList(messageList)
  const sseHasInProgress = sseList.some((t) => normalizeTodoStatus(t) === "in_progress")

  if (msgIsPlan && !overlap) return true

  if (msgIsPlan && !sseHasInProgress) {
    if (todoListContentSignature(messageList) !== todoListContentSignature(sseList)) {
      return true
    }
  }

  // SSE 已全部 completed：仅当消息流是 id 不重叠的新 Plan；同 id pending 快照必须忽略
  if (allTodosCompletedInList(sseList) && msgIsPlan && messageList.some((t) => !isTodoCompleted(t))) {
    return !overlap
  }

  return false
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
 * UI 唯一待办数据源：SSE store.todo + DB 轮询 reconcile + 消息流 todo_add 兜底。
 * fallback 来自消息流最新 todo_add；当 SSE 滞后于新 Plan 列表时优先 fallback。
 */
export function getSessionTodosForUi(
  store: Pick<SessionDataStore, "todo" | "session_status">,
  sessionID: string,
  fallback: Todo[] = [],
): Todo[] {
  if (!sessionID) return fallback
  const todoBucket = store.todo ?? {}
  const hasSseEntry = Object.prototype.hasOwnProperty.call(todoBucket, sessionID)
  const fromSse = hasSseEntry ? todoBucket[sessionID] : undefined
  const fromDb = getPersistedSessionTodos(sessionID) ?? []

  // SSE 已推送空列表：completed 后整表物理删除；勿用消息里未更新的 todo_add 快照（仍为 pending）
  if (hasSseEntry && fromSse!.length === 0) {
    if (fromDb.length > 0 && allTodosCompletedInList(fromDb)) return []
    if (isStaleMessageStreamTodoSnapshot(fallback, sessionID, fromDb)) return []
    if (fallback.length > 0 && !allTodosCompletedInList(fallback)) {
      const status = store.session_status?.[sessionID]
      const sessionIdle = !status || status.type === "idle"
      if (sessionIdle) return []
      return fallback
    }
    return []
  }

  const sseList = fromSse ?? []
  const merged = reconcileTodoLists(sseList, fromDb)

  if (isStaleMessageStreamTodoSnapshot(fallback, sessionID, merged.length ? merged : fromDb)) {
    if (merged.length > 0) return merged
    return []
  }

  if (shouldPreferMessageStreamTodoList(merged, fallback)) {
    if (fallback.length > 0 && merged.length > 0 && todoListsHaveIdOverlap(merged, fallback)) {
      return reconcileTodoLists(fallback, merged)
    }
    return fallback
  }

  if (merged.length > 0) {
    if (fallback.length > 0 && todoListsHaveIdOverlap(merged, fallback)) {
      return reconcileTodoLists(merged, fallback)
    }
    return merged
  }
  if (isStaleMessageStreamTodoSnapshot(fallback, sessionID, fromDb)) return []
  return fallback
}

/** @deprecated 使用 getSessionTodosForUi */
export function getLiveSessionTodos(
  store: Pick<SessionDataStore, "todo" | "session_status">,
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
  // 编排器 RUNNING/PAUSED 时视为执行活跃期（避免条间 idle 闪灭）
  if (store.orchestratorState === "RUNNING" || store.orchestratorState === "PAUSED") return true
  const todos = getSessionTodosForUi(store, sessionID)
  if (!todos.length) return false
  const summary = executionStepSummary(todos)
  // 已启动执行但未全部完成：条间 session idle 仍算批量执行期
  if (!summary.allDone && (summary.completed > 0 || summary.hasInProgress)) return true
  const status = store.session_status[sessionID]
  if (!status || status.type === "idle") return false
  // session busy 但尚无 completed/in_progress：新 turn 规划中，勿把旧 pending 0/3 当作执行期
  if (summary.completed === 0 && !summary.hasInProgress) return false
  return !summary.allDone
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

/** synthetic 编排执行轮 user 文案解析（TodoOrchestrator.buildExecutionPrompt） */
export type SyntheticExecutionPrompt = {
  step: number
  total: number
  title?: string
}

export function parseSyntheticExecutionPrompt(text: string): SyntheticExecutionPrompt | undefined {
  const trimmed = text.trim()
  if (!trimmed) return undefined

  let step: number | undefined
  let total: number | undefined

  const zhMatch = trimmed.match(/第\s*(\d+)\s*\/\s*(\d+)\s*条待办/)
  if (zhMatch) {
    step = Number(zhMatch[1])
    total = Number(zhMatch[2])
  } else {
    const enMatch = trimmed.match(/executing todo step\s*(\d+)\s*\/\s*(\d+)/i)
    if (enMatch) {
      step = Number(enMatch[1])
      total = Number(enMatch[2])
    }
  }

  if (!step || !total || step < 1 || total < 1) return undefined

  let title: string | undefined
  const zhTitle = trimmed.match(/当前待办[：:]\s*([^\n]+)/)
  if (zhTitle?.[1]) title = truncateTodoContent(zhTitle[1].trim(), 32)
  else {
    const enTitle = trimmed.match(/Current todo:\s*([^\n]+)/i)
    if (enTitle?.[1]) title = truncateTodoContent(enTitle[1].trim(), 32)
  }

  return { step, total, title }
}

/** 与 TodoTurnGuard.isTodoExecutionPrompt 对齐：仅待办编排 execute_async 拟合 user 文案 */
export function isTodoOrchestrationSyntheticText(text: string): boolean {
  const trimmed = text.trim()
  if (!trimmed) return false
  return /你现在只执行第\s*\d+\s*\/\s*\d+\s*条待办/i.test(trimmed)
    || /you are now executing todo step\s*\d+\s*\/\s*\d+/i.test(trimmed)
}

/** 已完成步骤的冻结过渡行文案 */
export function formatCompletedTodoTransitionLabel(parsed: SyntheticExecutionPrompt): string {
  const { step, total, title } = parsed
  return title ? `已执行 ${step}/${total}：${title}` : `已执行 ${step}/${total}`
}

export function isCompletedTodoTransitionText(text: string | undefined): boolean {
  return Boolean(text?.startsWith("已执行"))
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

export { isPlanTodowritePart }

type SessionMessageRef = { id: string; role?: string }

/** 会话时间线中最后一条 user 消息下标 */
export function findLastUserMessageIndex(messages: SessionMessageRef[]): number {
  for (let i = messages.length - 1; i >= 0; i--) {
    if (messages[i]?.role === "user") return i
  }
  return -1
}

/** 指定 user 消息之后是否已有 todo_add / todo_get（含新一轮 Plan 写入） */
export function hasTodoBatchAfterMessageIndex(
  store: Pick<SessionDataStore, "part">,
  messages: SessionMessageRef[],
  afterIndex: number,
  sessionID: string,
): boolean {
  for (let i = afterIndex + 1; i < messages.length; i++) {
    const msg = messages[i]
    if (msg?.role !== "assistant") continue
    const parts = store.part[msg.id] ?? []
    for (const p of parts) {
      if (p?.type !== "tool") continue
      const tp = p as ToolPart
      if (tp.tool !== "todo_add" && tp.tool !== "todo_get") continue
      if (tp.tool === "todo_add" && tp.state?.status === "error") continue
      const todos = todosFromTodowritePart(tp)
      if (!todos.length) continue
      if (sessionID && isStaleMessageStreamTodoSnapshot(todos, sessionID)) continue
      return true
    }
  }
  return false
}

/** 当前 store/消息流中的待办是否属于「最后一条 user 消息」这一轮 */
export function isTodoBatchAnchoredToCurrentTurn(
  store: Pick<SessionDataStore, "part">,
  sessionID: string,
  messages: SessionMessageRef[],
): boolean {
  const userIdx = findLastUserMessageIndex(messages)
  if (userIdx < 0) return true
  return hasTodoBatchAfterMessageIndex(store, messages, userIdx, sessionID)
}

/**
 * 底部 Todo Dock 是否展示。
 * 新一轮 user 请求已发出、session busy 且尚无 todo_add 时隐藏，避免继续展示上一轮 0/3 与旧标题。
 */
export function shouldShowSessionTodoDock(input: {
  store: Pick<SessionDataStore, "todo" | "session_status" | "part"> & { orchestratorState?: string }
  sessionID: string
  messages: SessionMessageRef[]
  sessionBusy: boolean
  todos: Todo[]
}): boolean {
  if (!input.todos.length || !input.sessionID) return false
  if (isBatchExecutionActive(input.store, input.sessionID)) return true
  if (isTodoFinalReportPhase(input.store, input.sessionID)) return true
  return isTodoBatchAnchoredToCurrentTurn(input.store, input.sessionID, input.messages)
}

/** 从消息流中选取最新 todo_add/todo_get 列表（与 latestTodowritePartKey 同评分规则） */
export function todosFromLatestMessageStream(
  store: Pick<SessionDataStore, "part" | "message">,
  sessionID: string,
  messageIds?: Array<{ id: string; role?: string }>,
): Todo[] {
  if (!sessionID && !messageIds?.length) return []
  const msgs = messageIds ?? store.message[sessionID] ?? []
  let bestTodos: Todo[] = []
  let bestScore = -1
  const persisted = sessionID ? getPersistedSessionTodos(sessionID) : undefined
  const lastUserIdx = findLastUserMessageIndex(msgs)
  const scanFrom = lastUserIdx >= 0 ? lastUserIdx + 1 : 0

  for (let mi = scanFrom; mi < msgs.length; mi++) {
    const msg = msgs[mi]
    const parts = store.part[msg.id] ?? []
    for (const p of parts) {
      if (p?.type !== "tool") continue
      const tp = p as ToolPart
      if (tp.tool !== "todo_add" && tp.tool !== "todo_get") continue
      if (tp.tool === "todo_add" && tp.state?.status === "error") continue
      const todos = todosFromTodowritePart(tp)
      if (!todos.length) continue
      if (sessionID && isStaleMessageStreamTodoSnapshot(todos, sessionID, persisted)) continue
      const isPlan = isPlanTodowritePart(tp, todos)
      const score = todos.length * 10 + (isPlan ? 1000 : 0) + (tp.tool === "todo_add" ? 1 : 0)
      if (score >= bestScore) {
        bestScore = score
        bestTodos = todos
      }
    }
  }
  return bestTodos
}

export function latestTodowritePartKey(store: SessionDataStore, sessionID: string): string | undefined {
  if (!sessionID) return undefined
  let bestKey = ""
  let bestScore = -1
  const msgs = store.message[sessionID] ?? []
  const persisted = persistedTodosBySession[sessionID]
  const lastUserIdx = findLastUserMessageIndex(msgs)
  const scanFrom = lastUserIdx >= 0 ? lastUserIdx + 1 : 0
  for (let mi = scanFrom; mi < msgs.length; mi++) {
    const msg = msgs[mi]
    const parts = store.part[msg.id] ?? []
    for (const p of parts) {
      if (p?.type !== "tool") continue
      const tp = p as ToolPart
      if (tp.tool !== "todo_add" || tp.state?.status === "error") continue
      const todos = todosFromTodowritePart(tp)
      if (isStaleMessageStreamTodoSnapshot(todos, sessionID, persisted)) continue
      const isPlan = isPlanTodowritePart(tp, todos)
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
  // 待办清单统一由 Dock 展示；消息流 todo_add 不在会话时间线/过程视口渲染
  if (part?.tool === "todo_add") return false
  if (!sessionID) return true
  if (!messageID || !partID) return true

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