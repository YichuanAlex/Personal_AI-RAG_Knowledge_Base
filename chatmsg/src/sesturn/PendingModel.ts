import {
  AssistantMessage,
  Part as PartType,
  type PermissionRequest,
  ToolPart,
} from "../shared/sdk/client"
import { ArrayUtil } from "../shared/agutils/ArrayUtil"
import { computed, type ComputedRef } from "vue"
import type { SessionDataContext } from "../session/SessionDataContext"
import type { QuestionRequestLite, SurfaceRequest } from "../session/SessionDataContext"
import type { TurnTypes } from "./TurnTypes"
import type { ViewProps } from "./ViewProps"

type Data = ReturnType<typeof SessionDataContext.use>

/**
 * 单轮会话的权限/surface等待/shell 模式等「待处理」派生状态（Vue 版）
 */
export class PendingModel {
  static create(input: {
    props: ViewProps
    data: Data
    assistantMessages: ComputedRef<AssistantMessage[]>
    parts: ComputedRef<PartType[]>
    emptyParts: PartType[]
  }): TurnTypes.PendingModelState {
    const { props, data, assistantMessages, parts, emptyParts } = input

    const emptyPermissions: PermissionRequest[] = []
    const emptySurfaceRequests: SurfaceRequest[] = []
    const emptyQuestionRequests: QuestionRequestLite[] = []
    const emptyPermissionParts: { part: ToolPart; message: AssistantMessage }[] = []
    const emptySurfaceParts: { part: ToolPart; message: AssistantMessage }[] = []
    const emptyQuestionParts: { part: ToolPart; message: AssistantMessage }[] = []

    const permissions = computed(() => data.store.permission?.[props.sessionID] ?? emptyPermissions)
    const permissionCount = computed(() => permissions.value.length)
    const nextPermission = computed(() => permissions.value[0])

    /**
     * 路线 1：permission/surface 卡片不再「单独 callout」展示——
     * 时间线（AssistantTimelineView）内 ToolPartDisplay 已经自带权限按钮，
     * 折叠态已移除。这里保留计算逻辑以兼容潜在的外部消费方，TurnView 自己已不再渲染相关卡片。
     */
    const permissionParts = computed(() => {
      const next = nextPermission.value
      if (!next || !next.tool) return emptyPermissionParts
      const message = ArrayUtil.findLast(assistantMessages.value, (m) => m.id === next.tool!.messageID)
      if (!message) return emptyPermissionParts
      const msgParts = data.store.part[message.id] ?? emptyParts
      for (const part of msgParts) {
        if (part?.type !== "tool") continue
        const tool = part as ToolPart
        if (tool.callID === next.tool?.callID) return [{ part: tool, message }]
      }
      return emptyPermissionParts
    })

    // Surface 等待状态（替代 question）
    const surfaces = computed(() => data.store.surface?.[props.sessionID] ?? emptySurfaceRequests)
    const nextSurface = computed(() => surfaces.value[0])

    const surfaceParts = computed(() => {
      const next = nextSurface.value
      if (!next || !next.tool) return emptySurfaceParts
      const message = ArrayUtil.findLast(assistantMessages.value, (m) => m.id === next.tool!.messageID)
      if (!message) return emptySurfaceParts
      const msgParts = data.store.part[message.id] ?? emptyParts
      for (const part of msgParts) {
        if (part?.type !== "tool") continue
        const tool = part as ToolPart
        if (tool.callID === next.tool?.callID) return [{ part: tool, message }]
      }
      return emptySurfaceParts
    })

    const answeredSurfaceParts = computed(() => {
      if (surfaces.value.length > 0) return emptySurfaceParts
      const result: { part: ToolPart; message: AssistantMessage }[] = []
      for (const msg of assistantMessages.value) {
        const msgParts = data.store.part[msg.id] ?? emptyParts
        for (const part of msgParts) {
          if (part?.type !== "tool") continue
          const tool = part as ToolPart
          if (tool.tool !== "await_surface") continue
          // @ts-expect-error metadata may not exist on all tool states
          const answers = tool.state?.metadata?.answers
          if (answers && Object.keys(answers).length > 0) {
            result.push({ part: tool, message: msg })
          }
        }
      }
      return result
    })

    // ask_question 待处理状态（与 surface 平行的派生）
    const questions = computed(() => data.store.question?.[props.sessionID] ?? emptyQuestionRequests)
    const nextQuestion = computed(() => questions.value[0])

    const questionParts = computed(() => {
      const next = nextQuestion.value
      if (!next || !next.tool) return emptyQuestionParts
      const message = ArrayUtil.findLast(assistantMessages.value, (m) => m.id === next.tool!.messageID)
      if (!message) return emptyQuestionParts
      const msgParts = data.store.part[message.id] ?? emptyParts
      for (const part of msgParts) {
        if (part?.type !== "tool") continue
        const tool = part as ToolPart
        if (tool.callID === next.tool?.callID) return [{ part: tool, message }]
      }
      return emptyQuestionParts
    })

    const answeredQuestionParts = computed(() => {
      if (questions.value.length > 0) return emptyQuestionParts
      const result: { part: ToolPart; message: AssistantMessage }[] = []
      for (const msg of assistantMessages.value) {
        const msgParts = data.store.part[msg.id] ?? emptyParts
        for (const part of msgParts) {
          if (part?.type !== "tool") continue
          const tool = part as ToolPart
          if (tool.tool !== "ask_question") continue
          // @ts-expect-error metadata may not exist on all tool states
          const answers = tool.state?.metadata?.answers
          if (Array.isArray(answers) && answers.length > 0) {
            result.push({ part: tool, message: msg })
          }
        }
      }
      return result
    })

    const shellModePart = computed(() => {
      const p = parts.value
      if (p.length === 0) return
      if (!p.every((part) => part?.type === "text" && part?.synthetic)) return
      const msgs = assistantMessages.value
      if (msgs.length !== 1) return
      const msgParts = data.store.part[msgs[0].id] ?? emptyParts
      if (msgParts.length !== 1) return
      const assistantPart = msgParts[0]
      if (assistantPart?.type === "tool" && assistantPart.tool === "bash") return assistantPart as ToolPart
    })

    const isShellMode = computed(() => !!shellModePart.value)

    return {
      emptyPermissionParts,
      emptySurfaceParts,
      emptyQuestionParts,
      permissionCount,
      permissionParts,
      surfaceParts,
      answeredSurfaceParts,
      questionParts,
      answeredQuestionParts,
      shellModePart,
      isShellMode,
    }
  }
}