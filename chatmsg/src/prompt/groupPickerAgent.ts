/** 群组成员 seat id → /skill、/connector API 的 agent 参数（avatar 实例名 seat-{id}） */
export function seatIdToPickerAgent(seatId: string): string {
  const trimmed = seatId.trim()
  if (!trimmed) return trimmed
  return trimmed.startsWith("seat-") ? trimmed : `seat-${trimmed}`
}

/** 群组 bound 时：焦点成员 > 总管 > 单 agent 回落 */
export function resolveGroupPickerAgent(
  focusSeatId: string | null | undefined,
  coordinatorId: string | null | undefined,
  fallbackAgent?: string,
): string | undefined {
  if (focusSeatId) return seatIdToPickerAgent(focusSeatId)
  if (coordinatorId) return coordinatorId
  return fallbackAgent
}
