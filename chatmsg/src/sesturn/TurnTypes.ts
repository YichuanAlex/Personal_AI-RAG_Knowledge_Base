import type {
  AssistantMessage,
  FilePart,
  Message as MessageType,
  Part as PartType,
  TextPart,
  ToolPart,
  UserMessage,
} from "../shared/sdk/client"
import type { FileDiff } from "../shared/sdk"
import type { ComputedRef, Ref } from "vue"

/**
 * 单轮会话（ses-turn）模块的类型契约（Vue 版）
 *
 * 以命名空间收拢各 Model 的入参与出参形状。
 * Vue 版：Accessor → ComputedRef/Ref，Setter → 赋值函数，SetStoreFunction → reactive setter
 */
export namespace TurnTypes {
  /** session_status 空闲占位 */
  export type IdleStatus = { type: "idle" }

  /** Effects 层本地 store 形状 */
  export interface LocalStore {
    retrySeconds: number
    diffsOpen: string[]
    diffLimit: number
    status: string | undefined
    duration: string
  }

  /** MessageModel.create 返回值 */
  export interface MessageModelState {
    emptyMessages: MessageType[]
    emptyParts: PartType[]
    emptyFiles: FilePart[]
    emptyAssistant: AssistantMessage[]
    allMessages: ComputedRef<MessageType[]>
    messageIndex: ComputedRef<number>
    message: ComputedRef<UserMessage | undefined>
    lastUserMessageID: ComputedRef<string | undefined>
    isLastUserMessage: ComputedRef<boolean>
    /** 该 user turn 是否由 synthetic 文本触发（用于隐藏用户头像/气泡但保留 assistant 输出） */
    isSyntheticUserMessage: ComputedRef<boolean>
    parts: ComputedRef<PartType[]>
    attachmentParts: ComputedRef<FilePart[]>
    stickyParts: ComputedRef<PartType[]>
    assistantMessages: ComputedRef<AssistantMessage[]>
    lastAssistantMessage: ComputedRef<AssistantMessage | undefined>
    error: ComputedRef<unknown | undefined>
    errorDisplayMessage: ComputedRef<string>
    /** 全部 assistant 消息中最后一段非空 text part（路线 1：作为复制/导出/SummaryPanel 的唯一来源） */
    lastTextPart: ComputedRef<TextPart | undefined>
    /** 最后一段 text 的纯文本（trim 后），便于 actions/导出消费 */
    lastTextPartText: ComputedRef<string | undefined>
    hasSteps: ComputedRef<boolean>
  }

  /** PendingModel.create 返回值 */
  export interface PendingModelState {
    emptyPermissionParts: { part: ToolPart; message: AssistantMessage }[]
    emptySurfaceParts: { part: ToolPart; message: AssistantMessage }[]
    emptyQuestionParts: { part: ToolPart; message: AssistantMessage }[]
    permissionCount: ComputedRef<number>
    permissionParts: ComputedRef<{ part: ToolPart; message: AssistantMessage }[]>
    surfaceParts: ComputedRef<{ part: ToolPart; message: AssistantMessage }[]>
    answeredSurfaceParts: ComputedRef<{ part: ToolPart; message: AssistantMessage }[]>
    /** ask_question 当前 pending 的 ToolPart 列表（最多 1 项） */
    questionParts: ComputedRef<{ part: ToolPart; message: AssistantMessage }[]>
    /** 已回答的 ask_question ToolPart 列表（pending 清空后用于 timeline 展示） */
    answeredQuestionParts: ComputedRef<{ part: ToolPart; message: AssistantMessage }[]>
    shellModePart: ComputedRef<ToolPart | undefined>
    isShellMode: ComputedRef<boolean>
  }

  /** WorkingModel.create 返回值 */
  export interface WorkingModelState {
    emptyDiffs: FileDiff[]
    idle: IdleStatus
    rawStatus: ComputedRef<string | undefined>
    status: ComputedRef<{ type: string } & Record<string, unknown>>
    working: ComputedRef<boolean>
    retry: ComputedRef<
      | {
          type: "retry"
          message: string
          next?: number
          attempt?: number
        }
      | undefined
    >
    /** 路线 1：仅取「最后一段 text」作为复制/导出来源 */
    response: ComputedRef<string | undefined>
    /** 最后一段 text 的 partID（用于 timeline 中标识「最终回复」卡片） */
    responsePartId: ComputedRef<string | undefined>
    /** 优先 props.responseText（分享页全文场景），否则取 response（最后一段 text） */
    displayResponse: ComputedRef<string>
    messageDiffs: ComputedRef<FileDiff[]>
    hasDiffs: ComputedRef<boolean>
  }

  /** EffectsModel.create 返回值 */
  export interface EffectsModelState {
    copied: Ref<boolean>
    feedback: Ref<"up" | "down" | null>
    setFeedback: (v: "up" | "down" | null) => void
    handleCopy: () => Promise<void>
    rootRef: Ref<HTMLDivElement | undefined>
    stickyRef: Ref<HTMLDivElement | undefined>
    setRootRef: (el: HTMLDivElement | undefined) => void
    setStickyRef: (el: HTMLDivElement | undefined) => void
    store: LocalStore
    setStore: <K extends keyof LocalStore>(key: K, value: LocalStore[K]) => void
    autoScroll: ReturnType<typeof import("../shared/hooks/useAutoScroll").useAutoScroll>
  }
}