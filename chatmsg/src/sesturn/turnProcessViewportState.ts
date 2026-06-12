export type ProcessPanelWatchState = {
  working: boolean
  settled: boolean
}

/** 仅在状态「刚变为应收起」时自动折叠，避免用户手动展开后被反复打回 */
export function resolveProcessPanelExpanded(
  next: ProcessPanelWatchState,
  prev: ProcessPanelWatchState | undefined,
  userExpanded: boolean,
): boolean {
  const wasSettled = prev?.settled ?? false
  const wasWorking = prev?.working ?? next.working
  if (next.settled && !wasSettled) return false
  if (!next.working && wasWorking && next.settled) return false
  return userExpanded
}
