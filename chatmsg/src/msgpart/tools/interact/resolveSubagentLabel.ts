const INVALID_SUBAGENT_LABELS = new Set(["task"])

const SUBAGENT_PARAM_LABEL: Record<string, { zh: string; en: string }> = {
  build: { zh: "Build智能体", en: "Build agent" },
  plan: { zh: "Plan智能体", en: "Plan agent" },
  ask: { zh: "Ask智能体", en: "Ask agent" },
  general: { zh: "General智能体", en: "General agent" },
  explore: { zh: "Explore智能体", en: "Explore agent" },
}

/** task 工具卡片标题 — 固定为工具名 */
export const TASK_TOOL_TITLE = "task"

/** 解析 task 委派目标子智能体 id（不含工具名 fallback） */
export function resolveSubagentLabel(
  input: Record<string, unknown> = {},
  metadata?: Record<string, unknown> | null,
): string {
  const pick = (v: unknown): string =>
    typeof v === "string" && v.trim().length > 0 ? v.trim() : ""

  const raw =
    pick(input.subagent_type) ||
    pick(input.subagentType) ||
    pick(metadata?.subagentType) ||
    pick(metadata?.subagent_type) ||
    pick(metadata?.agent) ||
    "general"

  return INVALID_SUBAGENT_LABELS.has(raw.toLowerCase()) ? "general" : raw
}

/** task 工具的 subagent_type 参数展示，如 Build智能体 */
export function formatSubagentParamLabel(
  input: Record<string, unknown> = {},
  metadata?: Record<string, unknown> | null,
  lang: "zh" | "en" = "zh",
): string {
  const id = resolveSubagentLabel(input, metadata)
  const mapped = SUBAGENT_PARAM_LABEL[id]?.[lang]
  if (mapped) return mapped
  return lang === "zh" ? `${id}智能体` : `${id} agent`
}
