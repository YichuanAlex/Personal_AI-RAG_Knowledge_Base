/** 群组成员 seat id → /skill、/connector API 的 agent 参数（avatar 实例名 seat-{id}） */
export function seatIdToPickerAgent(seatId: string): string {
  const trimmed = seatId.trim()
  if (!trimmed) return trimmed
  return trimmed.startsWith("seat-") ? trimmed : `seat-${trimmed}`
}

/**
 * 技能 / 连接器下拉用的 agent 参数。
 * 仅当输入框 @ 成员 chip 聚焦时切换到该席位；否则始终用用户手动选中的智能体。
 */
export function resolveGroupPickerAgent(
  focusSeatId: string | null | undefined,
  selectedAgent?: string,
): string | undefined {
  if (focusSeatId) return seatIdToPickerAgent(focusSeatId)
  return selectedAgent
}
