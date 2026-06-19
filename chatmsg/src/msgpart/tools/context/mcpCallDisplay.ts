/** MCP 桥接工具 mcp_call 的触发条摘要与详情格式化（纯函数，便于单测） */

const SUMMARY_KEYS = [
  "applicationId",
  "diseaseType",
  "patientId",
  "query",
  "id",
  "name",
  "sql",
  "ts_code",
  "trade_date",
  "start_date",
  "end_date",
]

const KNOWN_TOOL_KEY_PREFIXES = ["mdt_clinical_", "tushare_mcp_"] as const

export function truncateText(s: string, max: number): string {
  return s.length > max ? s.slice(0, max) + "…" : s
}

/** tool_key 启发式解析 MCP server（如 mdt_clinical_* → mdt-clinical） */
export function resolveServerFromToolKey(toolKey: string): string | undefined {
  const key = toolKey?.trim()
  if (!key) return undefined
  for (const prefix of KNOWN_TOOL_KEY_PREFIXES) {
    if (key.startsWith(prefix)) {
      const serverPart = prefix.slice(0, -1)
      const hyphen = serverPart.replace(/_/g, "-")
      return hyphen.endsWith("-") ? hyphen.slice(0, -1) : hyphen
    }
  }
  const idx = key.indexOf("_")
  if (idx > 0) return key.slice(0, idx)
  return undefined
}

/** 去掉 server 前缀后的短工具名 */
export function shortToolNameFromKey(toolKey: string): string {
  const key = toolKey?.trim()
  if (!key) return "mcp_call"
  for (const prefix of KNOWN_TOOL_KEY_PREFIXES) {
    if (key.startsWith(prefix)) return key.slice(prefix.length)
  }
  const parts = key.split("_")
  if (parts.length > 2) return parts.slice(2).join("_")
  if (parts.length === 2) return parts[1]
  return key
}

export function parseMcpCallArguments(raw: unknown): Record<string, unknown> | null {
  if (raw == null) return null
  if (typeof raw === "object" && !Array.isArray(raw)) {
    return raw as Record<string, unknown>
  }
  if (typeof raw !== "string") return null
  const trimmed = raw.trim()
  if (!trimmed) return null
  try {
    const parsed = JSON.parse(trimmed) as unknown
    if (parsed && typeof parsed === "object" && !Array.isArray(parsed)) {
      return parsed as Record<string, unknown>
    }
  } catch {
    // 流式过程中 arguments 可能是不完整 JSON
  }
  return null
}

export function buildMcpCallArgSummary(
  args: Record<string, unknown> | null,
  rawArguments?: unknown,
): string | undefined {
  const parts: string[] = []

  if (args) {
    for (const key of SUMMARY_KEYS) {
      const v = args[key]
      if (v == null || v === "") continue
      if (typeof v === "string" || typeof v === "number" || typeof v === "boolean") {
        parts.push(`${key}=${truncateText(String(v), 32)}`)
      }
    }
    for (const [k, v] of Object.entries(args)) {
      if (parts.some((p) => p.startsWith(`${k}=`) || p.startsWith(`${k}:`))) continue
      if (typeof v === "object" && v !== null && !Array.isArray(v)) {
        parts.push(`${k}: ${Object.keys(v as object).length} 项`)
      } else if (Array.isArray(v)) {
        parts.push(`${k}: ${v.length} 项`)
      } else if (
        parts.length === 0 &&
        (typeof v === "string" || typeof v === "number" || typeof v === "boolean")
      ) {
        parts.push(`${k}=${truncateText(String(v), 32)}`)
      }
      if (parts.length >= 3) break
    }
  }

  if (parts.length > 0) return truncateText(parts.join(" · "), 80)

  if (typeof rawArguments === "string" && rawArguments.trim()) {
    return truncateText(rawArguments.trim(), 80)
  }
  return undefined
}

export function formatJsonForPanel(value: unknown): string | undefined {
  if (value == null) return undefined
  if (typeof value === "string") {
    const trimmed = value.trim()
    if (!trimmed) return undefined
    try {
      return JSON.stringify(JSON.parse(trimmed), null, 2)
    } catch {
      return trimmed
    }
  }
  if (typeof value === "object") {
    try {
      return JSON.stringify(value, null, 2)
    } catch {
      return String(value)
    }
  }
  return String(value)
}

export function formatJsonMarkdown(value: unknown, fallbackRaw?: string): string {
  if (value != null && typeof value === "object") {
    return "```json\n" + JSON.stringify(value, null, 2) + "\n```"
  }
  if (typeof value === "string" && value.trim()) {
    const trimmed = value.trim()
    try {
      const parsed = JSON.parse(trimmed)
      return "```json\n" + JSON.stringify(parsed, null, 2) + "\n```"
    } catch {
      return "```json\n" + trimmed + "\n```"
    }
  }
  if (fallbackRaw?.trim()) {
    return "```\n" + fallbackRaw.trim() + "\n```"
  }
  return ""
}

export function buildMcpCallExpandMarkdown(
  toolKey: string,
  server: string | undefined,
  parsedArgs: Record<string, unknown> | null,
  rawArguments: unknown,
  output?: string,
): string {
  const argSummary = buildMcpCallArgSummary(parsedArgs, rawArguments)
  const summaryLines: string[] = []
  if (toolKey.trim()) summaryLines.push(`tool_key: ${toolKey.trim()}`)
  if (server?.trim()) summaryLines.push(`server: ${server.trim()}`)
  if (argSummary?.trim()) summaryLines.push(`arguments: ${argSummary.trim()}`)

  const sections: string[] = []
  if (summaryLines.length > 0) {
    sections.push(
      "**调用摘要**\n\n" + summaryLines.map((line) => `- ${line}`).join("\n"),
    )
  }
  const detail = buildMcpCallDetailMarkdown(parsedArgs, rawArguments, output)
  if (detail) sections.push(detail)
  return sections.join("\n\n")
}

export function buildMcpCallDetailMarkdown(
  parsedArgs: Record<string, unknown> | null,
  rawArguments: unknown,
  output?: string,
): string {
  const sections: string[] = []
  const argsMd = formatJsonMarkdown(parsedArgs ?? undefined, typeof rawArguments === "string" ? rawArguments : undefined)
  if (argsMd) sections.push("**参数**\n\n" + argsMd)
  const outMd = formatJsonMarkdown(undefined, output)
  if (outMd) sections.push("**结果**\n\n" + outMd)
  return sections.join("\n\n")
}
