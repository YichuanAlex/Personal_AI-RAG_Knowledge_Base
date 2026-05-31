import type {
  Message,
  Session,
  Part,
  FileDiff,
  SessionStatus,
  PermissionRequest,
  Todo,
} from "../shared/sdk"
import type { PermissionResponse } from "./types"
import { SimpleContext } from "../runtime/context/SimpleContext"
import { PreloadMultiFileDiffResult } from "@pierre/diffs/ssr"

/** Surface 请求类型（对应后端 SurfaceRequest schema） */
export type SurfaceRequest = {
  id: string
  sessionID: string
  surfaceId: string
  tool?: { messageID: string; callID: string }
  payload?: Record<string, unknown>
}

/** 问题控件类型 */
export type QuestionType = "choice" | "select" | "date" | "datetime" | "time" | "number" | "textarea"

/** 单道题（与后端 QuestionInfo schema 对齐，用于前端类型契约） */
export type QuestionInfoLite = {
  question: string
  header: string
  type?: QuestionType
  options?: { label: string; description: string }[]
  multiple?: boolean
  custom?: boolean
  // date / datetime
  minDate?: string
  maxDate?: string
  // time
  minTime?: string
  maxTime?: string
  // number
  min?: number
  max?: number
  step?: number
  unit?: string
  // textarea
  placeholder?: string
  maxLength?: number
}

/** 问题请求类型（对应后端 QuestionRequest schema） */
export type QuestionRequestLite = {
  id: string
  sessionID: string
  questions: QuestionInfoLite[]
  tool?: { messageID: string; callID: string }
}

/** SDK 会话树在 Provider 中注入的 store 形状（session / message / part / diff 等） */
export type SessionDataStore = {
  session: Session[]
  session_status: {
    [sessionID: string]: SessionStatus
  }
  session_diff: {
    [sessionID: string]: FileDiff[]
  }
  session_diff_preload?: {
    [sessionID: string]: PreloadMultiFileDiffResult<any>[]
  }
  permission?: {
    [sessionID: string]: PermissionRequest[]
  }
  surface?: {
    [sessionID: string]: SurfaceRequest[]
  }
  question?: {
    [sessionID: string]: QuestionRequestLite[]
  }
  todo?: {
    [sessionID: string]: Todo[]
  }
    message: {
    [sessionID: string]: Message[]
  }
  part: {
    [messageID: string]: Part[]
  }
}

export type PermissionRespondFn = (input: {
  sessionID: string
  permissionID: string
  response: PermissionResponse
}) => void

export type SurfaceReplyFn = (input: { requestID: string; answers: Record<string, string[]> }) => void

export type SurfaceRejectFn = (input: { requestID: string }) => void

/** 问题答复回调：按 question 顺序提交 string[][] */
export type QuestionReplyFn = (input: { requestID: string; answers: string[][] }) => void

export type QuestionRejectFn = (input: { requestID: string }) => void

export type NavigateToSessionFn = (sessionID: string) => void
export type OpenChildSessionOverlayFn = (sessionID: string) => void

/** 编排器回调：按 id 单条更新 todo 状态（调 PUT /session/{sid}/todo/{todoId}） */
export type UpdateTodoStatusFn = (sessionID: string, todoId: string, status: string) => Promise<void>

/** 编排器回调：发送单条执行 prompt（推荐调 POST /session/{sid}/todo/execute_async） */
export type SendSinglePromptFn = (sessionID: string, content: string, agent?: string) => void

/** 编排器 idle 推进回调：SSE idle 时宿主调用，编排器推进到下一条待办 */
export type OrchestratorIdleFn = () => Promise<void>

/** 编排器取消回调：用户点击 Stop 时宿主调用，编排器停止推进 */
export type OrchestratorCancelFn = () => void

export type RegisterOrchestratorIdleFn = (fn: OrchestratorIdleFn) => void

export type RegisterOrchestratorCancelFn = (fn: OrchestratorCancelFn) => void

export type GetCurrentAgentNameFn = () => string
export type RequestScrollToBottomFn = () => void
export type SwitchCurrentAgentFn = (agent: string) => void

export type SessionDataContextProviderProps = {
  data: SessionDataStore
  directory: string
  onPermissionRespond?: PermissionRespondFn
  onSurfaceReply?: SurfaceReplyFn
  onSurfaceReject?: SurfaceRejectFn
  onQuestionReply?: QuestionReplyFn
  onQuestionReject?: QuestionRejectFn
  onNavigateToSession?: NavigateToSessionFn
  onOpenChildSessionOverlay?: OpenChildSessionOverlayFn
    /** 编排器回调：按 id 单条更新 todo 状态（调 PUT /session/{sid}/todo/{todoId}） */
  onUpdateTodoStatus?: UpdateTodoStatusFn
  /** 编排器回调：发送单条执行 prompt（推荐调 POST /session/{sid}/todo/execute_async） */
  onSendSinglePrompt?: SendSinglePromptFn
  /** 注册编排器 idle 回调：DockLite 组件注册其 orchestrator.onAgentIdle */
  onRegisterOrchestratorIdle?: RegisterOrchestratorIdleFn
  /** 注册编排器 cancel 回调：DockLite 组件注册其 orchestrator.cancelOrchestrator */
  onRegisterOrchestratorCancel?: RegisterOrchestratorCancelFn
  /** 输入区当前选中的智能体（用于待办执行门禁，不自动切换） */
  getCurrentAgentName?: GetCurrentAgentNameFn
  /** 系统信号触发的智能体切换（如 plan_exit 回切 originAgent） */
  onSwitchCurrentAgent?: SwitchCurrentAgentFn
  /** 请求滚动到底部（如点击"开始执行"时触发贴底滚动） */
  requestScrollToBottom?: RequestScrollToBottomFn
}

/** plan_exit 触发的待办自动执行信号（仅 SSE 实时到达时生效） */
export type PlanExitAutoRunSignal = {
  key: string
  targetAgent?: string
}

export type PlanExitAutoRunHandler = (signal: PlanExitAutoRunSignal) => void
export type PlanExitHistoryLoadedHandler = (sessionId: string) => void

/** `SessionDataContext.use()` 返回的注入对象 */
export type SessionData = {
  store: SessionDataStore
  directory: string
  respondToPermission?: PermissionRespondFn
  replyToSurface?: SurfaceReplyFn
  rejectSurface?: SurfaceReplyFn
  replyToQuestion?: QuestionReplyFn
  rejectQuestion?: QuestionRejectFn
    /** 编排器回调：按 id 单条更新 todo 状态 */
  updateTodoStatus?: UpdateTodoStatusFn
  /** 编排器回调：发送单条执行 prompt */
  sendSinglePrompt?: SendSinglePromptFn
  /** 触发编排器 idle 推进（SSE idle 时宿主调用） */
  triggerOrchestratorIdle?: OrchestratorIdleFn
  /** 注册编排器 idle 回调 */
  registerOrchestratorIdle?: RegisterOrchestratorIdleFn
  /** 触发编排器取消（用户点击 Stop 时宿主调用） */
  triggerOrchestratorCancel?: OrchestratorCancelFn
  /** 注册编排器 cancel 回调 */
  registerOrchestratorCancel?: RegisterOrchestratorCancelFn
  getCurrentAgentName?: GetCurrentAgentNameFn
  switchCurrentAgent?: SwitchCurrentAgentFn
  requestScrollToBottom?: RequestScrollToBottomFn
  /** 未传 `onNavigateToSession` 时由库内默认实现跳转（与 useSessionList 路径一致） */
  navigateToSession: NavigateToSessionFn
  /** 子会话覆盖层打开（宿主可选实现） */
  openChildSessionOverlay?: OpenChildSessionOverlayFn
  /** 注册 plan_exit 实时自动执行信号回调（DockLite 挂载时注册） */
  registerPlanExitAutoRun?: (fn: PlanExitAutoRunHandler) => void
  /** SSE 收到 plan_exit 完成时触发（SessionPageView 调用） */
  triggerPlanExitAutoRun?: PlanExitAutoRunHandler
  /** 注册历史消息加载完成回调（用于标记历史 plan_exit 已消费） */
  registerPlanExitHistoryLoaded?: (fn: PlanExitHistoryLoadedHandler) => void
  /** 历史消息已从 API 加载完成（SessionPageView 在 rehydrate 前调用） */
  notifyPlanExitHistoryLoaded?: (sessionId: string) => void
  /** 该会话历史消息是否已加载（供编排器判断是否可消费历史 plan_exit） */
  isPlanExitHistoryLoaded?: (sessionId: string) => boolean
}

/**
 * 判断一个交互表单（Surface 或 Question）是否已过期。
 * 过期条件：消息列表中存在比该表单所属 assistant 消息更晚的 user 消息，
 * 说明用户已跳过此表单进入下一轮对话。
 */
export function isInteractFormExpired(
  store: Pick<SessionDataStore, "message">,
  sessionID: string,
  formMessageID: string | undefined,
): boolean {
  if (!formMessageID) return false
  const msgs = store.message[sessionID]
  if (!msgs || msgs.length === 0) return false
  const idx = msgs.findIndex((m) => m.id === formMessageID)
  if (idx < 0) return false
  return msgs.slice(idx + 1).some((m) => m.role === "user")
}

function defaultNavigateToSession(directory: string, sessionID: string) {
  void directory
  if (!sessionID) return
  if (typeof window !== "undefined") {
    window.location.assign(`/session/${sessionID}`)
  }
}

const bundle = SimpleContext.create({
  name: "SessionDataContext",
  gate: false,
  init: (props: SessionDataContextProviderProps) => {
    const navigateToSession: NavigateToSessionFn =
      props.onNavigateToSession ?? ((sessionID) => defaultNavigateToSession(props.directory, sessionID))
    // 编排器 idle 回调桥接：DockLite 注册 → SessionPageView 在 SSE idle 时触发
    let orchestratorIdleFn: OrchestratorIdleFn | undefined
    const registerOrchestratorIdle: RegisterOrchestratorIdleFn = (fn) => { orchestratorIdleFn = fn }
    const triggerOrchestratorIdle: OrchestratorIdleFn = () => orchestratorIdleFn?.() ?? Promise.resolve()

    // 编排器 cancel 回调桥接：DockLite 注册 → SessionPageView 在用户 Stop 时触发
    let orchestratorCancelFn: OrchestratorCancelFn | undefined
    const registerOrchestratorCancel: RegisterOrchestratorCancelFn = (fn) => { orchestratorCancelFn = fn }
    const triggerOrchestratorCancel: OrchestratorCancelFn = () => orchestratorCancelFn?.()

    const effectiveRegister = props.onRegisterOrchestratorIdle ?? registerOrchestratorIdle
    const effectiveRegisterCancel = props.onRegisterOrchestratorCancel ?? registerOrchestratorCancel

    const planExitHistoryLoadedSessions = new Set<string>()
    let planExitAutoRunHandler: PlanExitAutoRunHandler | undefined
    let planExitHistoryLoadedHandler: PlanExitHistoryLoadedHandler | undefined

    const registerPlanExitAutoRun: (fn: PlanExitAutoRunHandler) => void = (fn) => {
      planExitAutoRunHandler = fn
    }
    const triggerPlanExitAutoRun: PlanExitAutoRunHandler = (signal) => {
      planExitAutoRunHandler?.(signal)
    }
    const registerPlanExitHistoryLoaded: (fn: PlanExitHistoryLoadedHandler) => void = (fn) => {
      planExitHistoryLoadedHandler = fn
      for (const sid of planExitHistoryLoadedSessions) {
        fn(sid)
      }
    }
    const notifyPlanExitHistoryLoaded = (sessionId: string) => {
      if (!sessionId) return
      planExitHistoryLoadedSessions.add(sessionId)
      planExitHistoryLoadedHandler?.(sessionId)
    }
    const isPlanExitHistoryLoaded = (sessionId: string) => planExitHistoryLoadedSessions.has(sessionId)

    return {
      store: props.data,
      directory: props.directory,
      respondToPermission: props.onPermissionRespond,
      replyToSurface: props.onSurfaceReply,
      rejectSurface: props.onSurfaceReject,
      replyToQuestion: props.onQuestionReply,
      rejectQuestion: props.onQuestionReject,
            updateTodoStatus: props.onUpdateTodoStatus,
      sendSinglePrompt: props.onSendSinglePrompt,
      registerOrchestratorIdle: effectiveRegister,
      triggerOrchestratorIdle: props.onRegisterOrchestratorIdle ? undefined : triggerOrchestratorIdle,
      registerOrchestratorCancel: effectiveRegisterCancel,
      triggerOrchestratorCancel: props.onRegisterOrchestratorCancel ? undefined : triggerOrchestratorCancel,
      getCurrentAgentName: props.getCurrentAgentName,
      switchCurrentAgent: props.onSwitchCurrentAgent,
      requestScrollToBottom: props.requestScrollToBottom,
      navigateToSession,
      openChildSessionOverlay: props.onOpenChildSessionOverlay,
      registerPlanExitAutoRun,
      triggerPlanExitAutoRun,
      registerPlanExitHistoryLoaded,
      notifyPlanExitHistoryLoaded,
      isPlanExitHistoryLoaded,
    }
  },
})

/**
 * 会话与消息主数据上下文（Vue 版）
 *
 * 在 setup() 中调用 provideSessionData 注入 SDK 会话树，
 * 子组件内用 useSessionData 读取 store 与方法。
 */
export class SessionDataContext {
  /** 在 setup() 中调用：provide 上下文值 */
  static provide = bundle.provider

  /** 在 setup() 中调用：inject 上下文值 */
  static use = bundle.use
}