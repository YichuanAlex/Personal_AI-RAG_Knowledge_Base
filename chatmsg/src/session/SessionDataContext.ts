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

/** SDK 会话树在 Provider 中注入的 store  shape（session / message / part / diff 等） */
export type SessionCompactPhase = {
  active?: boolean
  startedAt?: number
  entryPoint?: string
  layer?: number
  lastDurationMs?: number
  lastCompletedAt?: number
  lastEntryPoint?: string
}

export type SessionDataStore = {
  session: Session[]
  session_status: {
    [sessionID: string]: SessionStatus
  }
  session_compact?: {
    [sessionID: string]: SessionCompactPhase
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
  /** write 增量落盘后递增，供文件树刷新 */
  workspace_file_tick?: {
    [sessionID: string]: number
  }
}

export type PermissionRespondFn = (input: {
  sessionID: string
  permissionID: string
  response: PermissionResponse
}) => void

export type SurfaceReplyFn = (input: { requestID: string; answers: Record<string, string[]>}) => void

export type SurfaceRejectFn = (input: { requestID: string}) => void

/** 问题答复回调：按 question 顺序提交 string[][] */
export type QuestionReplyFn = (input: { requestID: string; answers: string[][]}) => void

export type QuestionRejectFn = (input: { requestID: string}) => void

export type NavigateToSessionFn = (sessionID: string) => void
export type OpenChildSessionOverlayFn = (sessionID: string) => void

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
  /** 输入区当前选中的智能体 */
  getCurrentAgentName?: GetCurrentAgentNameFn
  /** 系统信号触发的智能体切换（如 plan_exit 回切 originAgent） */
  onSwitchCurrentAgent?: SwitchCurrentAgentFn
  /** 请求滚动到底部（如点击"开始执行"时触发贴底滚动） */
  requestScrollToBottom?: RequestScrollToBottomFn
}

/** `SessionDataContext.use()` 返回的注入对象 */
export type SessionData = {
  store: SessionDataStore
  directory: string
  respondToPermission?: PermissionRespondFn
  replyToSurface?: SurfaceReplyFn
  rejectSurface?: SurfaceReplyFn
  replyToQuestion?: QuestionReplyFn
  rejectQuestion?: QuestionRejectFn
  getCurrentAgentName?: GetCurrentAgentNameFn
  switchCurrentAgent?: SwitchCurrentAgentFn
  requestScrollToBottom?: RequestScrollToBottomFn
  /** 未传 `onNavigateToSession` 时由库内默认实现跳转（与 useSessionList 路径一致） */
  navigateToSession: NavigateToSessionFn
  /** 子会话覆盖层打开（宿主可选实现） */
  openChildSessionOverlay?: OpenChildSessionOverlayFn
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

    return {
      store: props.data,
      directory: props.directory,
      respondToPermission: props.onPermissionRespond,
      replyToSurface: props.onSurfaceReply,
      rejectSurface: props.onSurfaceReject,
      replyToQuestion: props.onQuestionReply,
      rejectQuestion: props.onQuestionReject,
      getCurrentAgentName: props.getCurrentAgentName,
      switchCurrentAgent: props.onSwitchCurrentAgent,
      requestScrollToBottom: props.requestScrollToBottom,
      navigateToSession,
      openChildSessionOverlay: props.onOpenChildSessionOverlay,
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
