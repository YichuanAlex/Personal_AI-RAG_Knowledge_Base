import {
  AssistantMessage,
  FilePart,
  Message as MessageType,
  Part as PartType,
  TextPart,
  UserMessage,
} from "../shared/sdk/client"
import { Binary } from "../shared/agutils/Binary"
import { computed, type ComputedRef } from "vue"
import type { SessionDataContext } from "../session/SessionDataContext"
import type { I18nLike } from "../shared/types/i18n"
import { PartUtils } from "./PartUtils"
import { sortTimelinePartRefs } from "./turnTimelineOrder"
import type { TurnTypes } from "./TurnTypes"
import type { ViewProps } from "./ViewProps"

type I18n = I18nLike
type Data = ReturnType<typeof SessionDataContext.use>

/**
 * 单轮会话的消息与 assistant 派生状态（Vue 版）
 */
export class MessageModel {
  static create(input: { props: ViewProps; data: Data; i18n: I18n }): TurnTypes.MessageModelState {
    const { props, data, i18n } = input
    const emptyMessages: MessageType[] = []
    const emptyParts: PartType[] = []
    const emptyFiles: FilePart[] = []
    const emptyAssistant: AssistantMessage[] = []

    const allMessages = computed(() => data.store.message[props.sessionID] ?? emptyMessages)

    const messageIndex = computed(() => {
      const messages = allMessages.value ?? emptyMessages
      const result = Binary.search(messages, props.messageID, (m) => m.id)
      const index = result.found ? result.index : messages.findIndex((m) => m.id === props.messageID)
      if (index < 0) return -1
      const msg = messages[index]
      if (!msg || msg.role !== "user") return -1
      return index
    })

    const message = computed(() => {
      const index = messageIndex.value
      if (index < 0) return undefined
      const messages = allMessages.value ?? emptyMessages
      const msg = messages[index]
      if (!msg || msg.role !== "user") return undefined
      return msg as UserMessage
    })

    const lastUserMessageID = computed(() => {
      if (props.lastUserMessageID) return props.lastUserMessageID
      const messages = allMessages.value ?? emptyMessages
      for (let i = messages.length - 1; i >= 0; i--) {
        const msg = messages[i]
        if (msg?.role === "user") return msg.id
      }
      return undefined
    })

    const isLastUserMessage = computed(() => props.messageID === lastUserMessageID.value)

    const parts = computed(() => {
      const msg = message.value
      if (!msg) return emptyParts
      return data.store.part[msg.id] ?? emptyParts
    })

    const isSyntheticUserMessage = computed(() => {
      const msgParts = parts.value
      if (msgParts.length === 0) return false
      let hasTextPart = false
      for (const part of msgParts) {
        if (!part) continue
        if (part.type === "text") {
          hasTextPart = true
          const textPart = part as TextPart & { synthetic?: boolean; ignored?: boolean }
          const hasVisibleText = !textPart.synthetic && !textPart.ignored && (textPart.text ?? "").trim().length > 0
          if (hasVisibleText) return false
          continue
        }
        // synthetic 执行转入只应包含 text；出现其他 part 时按正常用户消息展示
        return false
      }
      return hasTextPart
    })

    const attachmentParts = computed(() => {
      const msgParts = parts.value
      if (msgParts.length === 0) return emptyFiles
      return msgParts.filter((part) => PartUtils.isAttachment(part)) as FilePart[]
    })

    const stickyParts = computed(() => {
      const msgParts = parts.value
      if (msgParts.length === 0) return emptyParts
      if (attachmentParts.value.length === 0) return msgParts
      return msgParts.filter((part) => !PartUtils.isAttachment(part))
    })

    const assistantMessages = computed(() => {
      const msg = message.value
      if (!msg) return emptyAssistant
      const messages = allMessages.value ?? emptyMessages
      const index = messageIndex.value
      if (index < 0) return emptyAssistant
      const result: AssistantMessage[] = []
      for (let i = index + 1; i < messages.length; i++) {
        const item = messages[i]
        if (!item) continue
        if (item.role === "user") break
        if (item.role === "assistant" && item.parentID === msg.id) result.push(item as AssistantMessage)
      }
      return result
    })

    const lastAssistantMessage = computed(() => assistantMessages.value.at(-1))

    const isRateLimitError = (value: unknown): boolean => {
      if (!value || typeof value !== "object") return false
      const errorLike = value as { data?: { message?: string; statusCode?: number } }
      if (errorLike.data?.statusCode === 429) return true
      const msg = errorLike.data?.message?.toLowerCase()
      if (!msg) return false
      return msg.includes("rate") && (msg.includes("limit") || msg.includes("increased") || msg.includes("too quickly"))
    }

    const isRetrying = computed(() => data.store.session_status[props.sessionID]?.type === "retry")

    const error = computed(() => {
      const raw = assistantMessages.value.find((m) => m.error)?.error
      if (isRateLimitError(raw) && isRetrying.value) return undefined
      return raw
    })

    const errorDisplayMessage = computed(() => {
      const e = error.value
      if (!e) return ""
      const msg = (e as { data?: { message?: string }; name?: string }).data?.message as string | undefined
      const name = (e as { name?: string }).name
      if (name === "MessageAbortedError" || msg === "The operation was aborted.") {
        return i18n.t("ui.error.operationAborted")
      }
      // 将技术错误映射为用户友好的中文提示
      if (msg?.includes("Stream chunk timed out")) return i18n.t("ui.error.streamTimeout")
      if (msg?.includes("rate limit") || msg?.includes("RateLimitError")) return i18n.t("ui.error.rateLimit")
      if (msg?.includes("connection") || msg?.includes("network") || msg?.includes("NetworkError")) return i18n.t("ui.error.networkError")
      if (msg?.includes("AbortError") || msg?.includes("aborted")) return i18n.t("ui.error.operationCancelled")
      if (msg) return i18n.t("ui.error.serviceUnavailable")
      return ""
    })

    /**
     * 最后一段非空 text part（路线 1）
     *
     * 改造前：合并所有 assistant 全部 text part 作为「回复」。会把工具调用前的过渡语
     * （如「我先帮你查一下…」）一并塞到回复区，导致出现「思考与回复并行」的视觉错觉。
     *
     * 改造后：仅取倒序扫描遇到的第一段「非空 text」作为最终回复来源，
     * 中间的过渡语保留在时间线里展示但不再进入复制/导出。
     */
    const lastTextPart = computed(() => {
      const refs: { part: TextPart }[] = []
      for (const msg of assistantMessages.value) {
        const msgParts = data.store.part[msg.id] ?? emptyParts
        for (const part of msgParts) {
          if (part?.type === "text" && (part as TextPart).text?.trim()) {
            refs.push({ part: part as TextPart })
          }
        }
      }
      if (refs.length === 0) return undefined
      const ordered = sortTimelinePartRefs(refs)
      for (let i = ordered.length - 1; i >= 0; i--) {
        const part = ordered[i]?.part
        const segment = (part as { metadata?: { segment?: string } }).metadata?.segment
        if (segment === "response") return part
      }
      return ordered.at(-1)?.part
    })

    const lastTextPartText = computed(() => {
      const part = lastTextPart.value
      if (!part) return undefined
      const text = (part.text ?? "").trim()
      return text.length > 0 ? text : undefined
    })

    const hasSteps = computed(() => {
      for (const m of assistantMessages.value) {
        const msgParts = data.store.part[m.id]
        if (!msgParts) continue
        for (const p of msgParts) {
          if (!p) continue
          switch (p.type) {
            case "tool":
            case "reasoning":
            case "step-start":
            case "step-finish":
              return true
            default:
              break
          }
        }
      }
      return false
    })

    return {
      emptyMessages,
      emptyParts,
      emptyFiles,
      emptyAssistant,
      allMessages,
      messageIndex,
      message,
      lastUserMessageID,
      isLastUserMessage,
      isSyntheticUserMessage,
      parts,
      attachmentParts,
      stickyParts,
      assistantMessages,
      lastAssistantMessage,
      error,
      errorDisplayMessage,
      lastTextPart,
      lastTextPartText,
      hasSteps,
    }
  }
}