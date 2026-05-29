import { AssistantMessage, Message as MessageType, Part as PartType, TextPart, ToolPart, UserMessage } from "../shared/sdk/client"
import type { FileDiff } from "../shared/sdk"
import { computed, type ComputedRef } from "vue"
import type { SessionDataContext } from "../session/SessionDataContext"
import type { I18nLike } from "../shared/types/i18n"
import { PartUtils } from "./PartUtils"
import type { TurnTypes } from "./TurnTypes"
import type { ViewProps } from "./ViewProps"

type I18n = I18nLike
type Data = ReturnType<typeof SessionDataContext.use>

/**
 * 单轮会话的运行态：状态文案、重试、回复聚合、diff 与 Markdown 展示策略（Vue 版）
 *
 * 路线 1：response 仅取「最后一段非空 text part」，不再合并多段。
 */
export class WorkingModel {
  static create(input: {
    props: ViewProps
    data: Data
    i18n: I18n
    message: ComputedRef<UserMessage | undefined>
    assistantMessages: ComputedRef<AssistantMessage[]>
    isLastUserMessage: ComputedRef<boolean>
    lastTextPart: ComputedRef<TextPart | undefined>
    lastTextPartText: ComputedRef<string | undefined>
    emptyMessages: MessageType[]
    emptyParts: PartType[]
    emptyDiffs: FileDiff[]
  }): TurnTypes.WorkingModelState {
    const {
      props,
      data,
      i18n,
      message,
      assistantMessages,
      isLastUserMessage,
      lastTextPart,
      lastTextPartText,
      emptyMessages,
      emptyParts,
      emptyDiffs,
    } = input

    const idle = { type: "idle" as const }

    const rawStatus = computed(() => {
      const msgs = assistantMessages.value
      let last: PartType | undefined
      let currentTask: ToolPart | undefined

      for (let mi = msgs.length - 1; mi >= 0; mi--) {
        const msgParts = data.store.part[msgs[mi].id] ?? emptyParts
        for (let pi = msgParts.length - 1; pi >= 0; pi--) {
          const part = msgParts[pi]
          if (!part) continue
          if (!last) last = part
          if (
            part.type === "tool" &&
            part.tool === "task" &&
            part.state &&
            "metadata" in part.state &&
            part.state.metadata?.sessionId &&
            part.state.status === "running"
          ) {
            currentTask = part as ToolPart
            break
          }
        }
        if (currentTask) break
      }

      const taskSessionId =
        currentTask?.state && "metadata" in currentTask.state
          ? (currentTask.state.metadata?.sessionId as string | undefined)
          : undefined

      if (taskSessionId) {
        const taskMessages = data.store.message[taskSessionId] ?? emptyMessages
        for (let mi = taskMessages.length - 1; mi >= 0; mi--) {
          const msg = taskMessages[mi]
          if (!msg || msg.role !== "assistant") continue
          const msgParts = data.store.part[msg.id] ?? emptyParts
          for (let pi = msgParts.length - 1; pi >= 0; pi--) {
            const part = msgParts[pi]
            if (part) return PartUtils.computeStatusFromPart(part, i18n.t)
          }
        }
      }

      return PartUtils.computeStatusFromPart(last, i18n.t)
    })

    const status = computed(() => data.store.session_status[props.sessionID] ?? idle)
    const working = computed(() => status.value.type !== "idle" && isLastUserMessage.value)
    const retry = computed(() => {
      if (!isLastUserMessage.value) return
      const s = status.value
      if (s.type !== "retry") return
      return s as { type: "retry"; message: string; next?: number; attempt?: number }
    })

    const response = computed(() => lastTextPartText.value)
    const responsePartId = computed(() => lastTextPart.value?.id)
    const displayResponse = computed(() => (props.responseText !== undefined ? props.responseText : response.value ?? ""))
    const messageDiffs = computed(() => message.value?.summary?.diffs ?? emptyDiffs)
    const hasDiffs = computed(() => messageDiffs.value.length > 0)

    return {
      emptyDiffs,
      idle,
      rawStatus,
      status,
      working,
      retry,
      response,
      responsePartId,
      displayResponse,
      messageDiffs,
      hasDiffs,
    }
  }
}