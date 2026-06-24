export type BatchCall = {
  tool?: string
  name?: string
  parameters?: Record<string, any> | string
  args?: Record<string, any> | string
  arguments?: Record<string, any> | string
}

export type BatchResult = {
  tool?: string
  status?: string
  result?: unknown
  error?: unknown
  durationMs?: number
  duration_ms?: number
}

export type BatchItem = {
  id: string
  tool: string
  status: "completed" | "error" | "running"
  input: Record<string, any>
  output: string
  durationSeconds?: number
}

export function safeParseJson(value: unknown): any {
  if (typeof value !== "string") return value
  const trimmed = value.trim()
  if (!trimmed || (!trimmed.startsWith("{") && !trimmed.startsWith("["))) return value
  try {
    return JSON.parse(trimmed)
  } catch {
    return value
  }
}

export function normalizeBatchCalls(input: Record<string, any> | undefined): BatchCall[] {
  if (!input) return []
  let calls: unknown = input.tool_calls ?? input.calls ?? input
  calls = safeParseJson(calls)
  if (calls && typeof calls === "object" && !Array.isArray(calls)) {
    const wrapped = calls as Record<string, unknown>
    calls = wrapped.tool_calls ?? wrapped.calls ?? calls
    calls = safeParseJson(calls)
  }
  return Array.isArray(calls) ? (calls as BatchCall[]) : []
}

export function normalizeBatchResults(rawOutput: string | undefined): BatchResult[] {
  const parsed = safeParseJson(rawOutput ?? "")
  if (!parsed || typeof parsed !== "object") return []
  const obj = parsed as Record<string, unknown>
  const results = obj.results
  return Array.isArray(results) ? (results as BatchResult[]) : []
}

export function normalizeStatus(raw: unknown): "completed" | "error" | "running" {
  const text = String(raw ?? "").toLowerCase()
  if (text === "success" || text === "completed") return "completed"
  if (text === "running" || text === "pending") return "running"
  return "error"
}

export function resolveDurationSecondsFromResult(result: BatchResult): number | undefined {
  const raw = result.durationMs ?? result.duration_ms
  const ms = typeof raw === "number" ? raw : typeof raw === "string" && /^\d+$/.test(raw.trim()) ? Number(raw) : NaN
  if (!Number.isFinite(ms) || ms <= 0) return undefined
  return Math.max(1, Math.ceil(ms / 1000))
}

export function toDisplayOutput(rawResult: unknown, rawError: unknown): string {
  if (rawError != null && String(rawError).trim()) return String(rawError)
  const parsed = safeParseJson(rawResult)
  if (parsed && typeof parsed === "object" && !Array.isArray(parsed)) {
    const obj = parsed as Record<string, unknown>
    const stdout = typeof obj.stdout === "string" ? obj.stdout.trim() : ""
    const stderr = typeof obj.stderr === "string" ? obj.stderr.trim() : ""
    if (stdout || stderr) return [stdout, stderr].filter(Boolean).join("\n")
    if (typeof obj.output === "string" && obj.output.trim()) return obj.output
    if (typeof obj.message === "string" && obj.message.trim()) return obj.message
    try {
      return JSON.stringify(obj, null, 2)
    } catch {
      return String(rawResult ?? "")
    }
  }
  return String(rawResult ?? "")
}

function normalizeCallInput(call: BatchCall): Record<string, any> {
  const raw = call.parameters ?? call.args ?? call.arguments ?? {}
  const parsed = safeParseJson(raw)
  return parsed && typeof parsed === "object" && !Array.isArray(parsed)
    ? (parsed as Record<string, any>)
    : {}
}

export function buildBatchItems(
  input: Record<string, any> | undefined,
  output: string | undefined,
): BatchItem[] {
  const inputCalls = normalizeBatchCalls(input)
  const outputResults = normalizeBatchResults(output)
  const maxLen = Math.max(inputCalls.length, outputResults.length)
  const built: BatchItem[] = []
  for (let i = 0; i < maxLen; i++) {
    const call = inputCalls[i] ?? {}
    const result = outputResults[i] ?? {}
    const tool = result.tool ?? call.tool ?? call.name ?? "unknown"
    const status = normalizeStatus(result.status ?? (result.error ? "error" : "success"))
    built.push({
      id: `${tool}-${i}`,
      tool,
      input: normalizeCallInput(call),
      status,
      output: toDisplayOutput(result.result, result.error),
      durationSeconds: resolveDurationSecondsFromResult(result),
    })
  }
  return built
}
