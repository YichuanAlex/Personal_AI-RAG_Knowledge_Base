import type { AssistantMessage, ToolPart } from "../shared/sdk/client"
import { resolveSubagentLabel } from "../msgpart/tools/interact/resolveSubagentLabel"
import type { TimelineFlatItem } from "./turnProcessArchive"

function taskPartInput(part: ToolPart): Record<string, unknown> {
  return (part.state?.input ?? {}) as Record<string, unknown>
}

function taskPartMetadata(part: ToolPart): Record<string, unknown> {
  return ((part.state as { metadata?: Record<string, unknown> } | undefined)?.metadata ??
    {}) as Record<string, unknown>
}

function taskPrompt(input: Record<string, unknown>): string {
  const raw = input.prompt
  return typeof raw === "string" ? raw.trim() : ""
}

/** LLM 发起的 task 工具调用（含并行参数或子会话 metadata） */
export function isAuthoritativeTaskToolPart(part: ToolPart): boolean {
  const input = taskPartInput(part)
  const meta = taskPartMetadata(part)
  if (meta.sessionId) return true
  if (input.execution_mode || input.executionMode) return true
  if (input.run_in_background || input.runInBackground) return true
  if (input.subagent_type || input.subagentType) return true
  if (input.description) return true
  return false
}

/** LoopSubtask 旧逻辑补写的镜像：仅 prompt，无委派参数/metadata */
function isLoopSubtaskMirrorCandidate(item: TimelineFlatItem): boolean {
  const part = item.part
  if (part.type !== "tool") return false
  const tp = part as ToolPart
  if (tp.tool !== "task") return false
  if (isAuthoritativeTaskToolPart(tp)) return false

  const input = taskPartInput(tp)
  if (!taskPrompt(input)) return false

  const hasDelegationParams =
    input.subagent_type ||
    input.subagentType ||
    input.description ||
    input.execution_mode ||
    input.executionMode ||
    input.run_in_background ||
    input.runInBackground

  return !hasDelegationParams
}

/**
 * LoopSubtask 在 TaskTool 已写入 tool part 后又补写一条镜像卡片（旧后端行为）。
 * 精简视口 / 时间线展示时隐藏镜像，只保留 LLM 侧那条。
 */
export function shouldHideLoopSubtaskMirrorTaskPart(
  item: TimelineFlatItem,
  allItems: TimelineFlatItem[],
): boolean {
  if (!isLoopSubtaskMirrorCandidate(item)) return false

  const tp = item.part as ToolPart
  const prompt = taskPrompt(taskPartInput(tp))

  const taskPartsOnMessage = allItems.filter(
    (x) =>
      x.messageID === item.messageID &&
      x.part.type === "tool" &&
      (x.part as ToolPart).tool === "task",
  )
  if (taskPartsOnMessage.length !== 1) return false

  return allItems.some((other) => {
    if (other.part.id === tp.id) return false
    const ot = other.part as ToolPart
    if (ot.tool !== "task") return false
    if (!isAuthoritativeTaskToolPart(ot)) return false
    return taskPrompt(taskPartInput(ot)) === prompt
  })
}

export function dedupeTaskToolMirrorParts(items: TimelineFlatItem[]): TimelineFlatItem[] {
  return items.filter((item) => !shouldHideLoopSubtaskMirrorTaskPart(item, items))
}

/** 供 Task 副标题解析：合并 message.agent 与 part metadata */
export function taskDelegationMetadata(
  part: ToolPart,
  message?: AssistantMessage,
): Record<string, unknown> {
  const meta = { ...taskPartMetadata(part) }
  const agent = message?.agent
  if (agent && !meta.agent) meta.agent = agent
  return meta
}

export function resolveTaskSubagentLabel(part: ToolPart, message?: AssistantMessage): string {
  return resolveSubagentLabel(taskPartInput(part), taskDelegationMetadata(part, message))
}
