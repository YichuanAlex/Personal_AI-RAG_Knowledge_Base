/** 群组成员 seat id → /skill、/connector API 的 agent 参数（avatar 实例名 seat-{id}） */
export function seatIdToPickerAgent(seatId: string): string {
  const trimmed = seatId.trim()
  if (!trimmed) return trimmed
  return trimmed.startsWith("seat-") ? trimmed : `seat-${trimmed}`
}

/**
 * 技能 / 连接器下拉用的 agent 参数。
 *
 * 优先级：
 * 1. 输入框 @ 成员 chip 聚焦 → 该席位（seat-{id}）
 * 2. 群组已绑定且未 @ 任何成员 → 群组总管（coordinator agent），避免残留的 selectedAgent
 *    （selectedAgent 是用户在 picker 里手动选的，不会随群组绑定自动切换，
 *     否则会出现切群组后仍显示旧 agent 技能的 BUG）
 * 3. 非群组 / 未绑定 → 用户手动选中的智能体
 */
export function resolveGroupPickerAgent(
  focusSeatId: string | null | undefined,
  selectedAgent: string | undefined,
  groupCoordinator: string | null | undefined = undefined,
): string | undefined {
  if (focusSeatId) return seatIdToPickerAgent(focusSeatId)
  if (groupCoordinator) return groupCoordinator
  return selectedAgent
}
