export type ProcessPanelWatchState = {
  working: boolean
  settled: boolean
}

/** null=跟随自动策略；true/false=用户手动展开/收起（流式中也生效） */
export type ProcessPanelUserOverride = boolean | null

export function resolveProcessPanelCollapsed(input: {
  userOverride: ProcessPanelUserOverride
  canAutoCollapse: boolean
  autoExpandedPref: boolean
}): boolean {
  if (input.userOverride === true) return false
  if (input.userOverride === false) return true
  if (input.canAutoCollapse) return !input.autoExpandedPref
  return false
}

/** 自动收起发生时清除手动覆盖，使表单/待办执行等自动策略生效 */
export function shouldClearUserOverrideForAutoCollapse(
  next: ProcessPanelWatchState,
  prev: ProcessPanelWatchState | undefined,
  autoExpandedPref: boolean,
): boolean {
  const wasSettled = prev?.settled ?? false
  const wasWorking = prev?.working ?? next.working
  if (next.settled && !wasSettled && !autoExpandedPref) return true
  if (!next.working && wasWorking && next.settled && !autoExpandedPref) return true
  return false
}

/** 仅在状态「刚变为应收起」时自动折叠，避免用户手动展开后被反复打回 */
export function resolveProcessPanelExpanded(
  next: ProcessPanelWatchState,
  prev: ProcessPanelWatchState | undefined,
  userExpanded: boolean,
  globalWorking?: boolean,
  /** 下方已有 ask/A2UI 常显区：即使整轮仍在 streaming 也应收起让出表单 */
  interactionDeliverablesBelow?: boolean,
): boolean {
  const wasSettled = prev?.settled ?? false
  const wasWorking = prev?.working ?? next.working
  const collapseDespiteGlobalWorking = interactionDeliverablesBelow === true
  /** 整轮流式未结束前不自动折叠，避免过渡语被收进已折叠的过程条（待办场景） */
  if (globalWorking && !collapseDespiteGlobalWorking) {
    if (next.settled && !wasSettled) return true
    if (!next.working && wasWorking && next.settled) return true
    return userExpanded
  }
  if (next.settled && !wasSettled) return false
  if (!next.working && wasWorking && next.settled) return false
  return userExpanded
}
