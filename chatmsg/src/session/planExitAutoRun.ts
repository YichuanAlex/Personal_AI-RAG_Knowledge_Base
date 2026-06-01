/** plan_exit 触发的待办自动执行信号 */
export type PlanExitAutoRunSignal = {
  key: string
  targetAgent?: string
}

type PlanExitPart = {
  id?: string
  type?: string
  tool?: string
  state?: { status?: string; metadata?: Record<string, unknown> }
  metadata?: Record<string, unknown>
}

/** 从 plan_exit 工具 part 解析自动执行信号；非 plan_exit 或不应自动执行时返回 null */
export function extractPlanExitAutoRunSignal(
  messageId: string,
  part: PlanExitPart,
): PlanExitAutoRunSignal | null {
  if (!messageId || !part?.id || part.type !== "tool" || part.tool !== "plan_exit") return null
  if (part.state?.status === "error" || part.state?.status === "running") return null
  const metadata = (part.state?.metadata ?? part.metadata ?? {}) as Record<string, unknown>
  const autoSwitch = metadata.autoSwitch === true
  const autoExecute = metadata.autoExecutePlanTodos === true || metadata.trigger === "plan_exit"
  if (!autoSwitch || !autoExecute) return null
  const target =
    typeof metadata.originAgent === "string"
      ? metadata.originAgent.trim()
      : typeof metadata.agent === "string"
        ? metadata.agent.trim()
        : ""
  return { key: `${messageId}:${part.id}`, targetAgent: target || undefined }
}

export function planExitConsumedStorageKey(sessionId: string): string {
  return `agentrt:todo-plan-exit-consumed:${sessionId}`
}

export function loadPersistedConsumedPlanExitSignals(sessionId: string): Set<string> {
  if (typeof sessionStorage === "undefined") return new Set()
  try {
    const raw = sessionStorage.getItem(planExitConsumedStorageKey(sessionId))
    if (!raw) return new Set()
    const parsed = JSON.parse(raw) as unknown
    if (!Array.isArray(parsed)) return new Set()
    return new Set(parsed.filter((k): k is string => typeof k === "string" && k.length > 0))
  } catch {
    return new Set()
  }
}

export function persistConsumedPlanExitSignals(sessionId: string, keys: Set<string>): void {
  if (typeof sessionStorage === "undefined") return
  try {
    sessionStorage.setItem(planExitConsumedStorageKey(sessionId), JSON.stringify([...keys]))
  } catch {
    /* ignore quota errors */
  }
}

/**
 * 历史 plan_exit 信号 bootstrap：全部标记已消费，但保留当次 live / SSE buffer 中的键。
 */
export function applyHistoricalPlanExitConsumption(
  historicalKeys: string[],
  existingConsumed: Set<string>,
  protectedKeys: string[] | null,
): Set<string> {
  const protectedSet = new Set(protectedKeys ?? [])
  const consumed = new Set(existingConsumed)
  for (const key of historicalKeys) {
    if (protectedSet.has(key)) continue
    consumed.add(key)
  }
  return consumed
}
