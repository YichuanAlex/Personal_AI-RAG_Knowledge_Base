/** 单轮 turn 底部操作栏（复制/导出/分享）是否应显示 */
export type TurnActionsReadyInput = {
  turnStillStreaming: boolean
  timelineInProgress: boolean
  /** 存在非空回复正文（复制/导出依赖此项，无正文不展示工具栏） */
  hasExportableBody: boolean
}

export type ExportableBodyPart = {
  type: string
  text?: string
}

/**
 * 从回复区条目或 final text part 解析可复制/导出的非空正文。
 */
export function resolveExportableBodyText(input: {
  responseParts: ExportableBodyPart[]
  finalTextPart?: ExportableBodyPart
}): string {
  for (const part of input.responseParts) {
    const text = partTextContent(part)
    if (text) return text
  }
  const finalText = partTextContent(input.finalTextPart)
  if (finalText) return finalText
  return ""
}

function partTextContent(part: ExportableBodyPart | undefined): string {
  if (!part) return ""
  if (part.type !== "text" && part.type !== "reasoning") return ""
  return (part.text ?? "").trim()
}

/**
 * 整轮 turn 结束且有可导出/可复制正文时，才显示底部操作栏。
 * 勿仅用 session_status：多步 turn 步骤间隙 session 可能 idle 但 turn 未 end-turn。
 * 仅有推理/工具过程、无正文时不显示（导出会提示「未找到回复内容」）。
 */
export function computeTurnActionsReady(input: TurnActionsReadyInput): boolean {
  if (input.turnStillStreaming) return false
  if (input.timelineInProgress) return false
  return input.hasExportableBody
}
