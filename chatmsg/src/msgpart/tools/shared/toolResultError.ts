/** 解析工具 JSON 结果中的 error 字段（后端 Map.error 会序列化进 output） */
export function parseToolResultError(output?: string): string | null {
  if (!output?.trim()) return null
  try {
    const parsed: unknown = JSON.parse(output)
    if (parsed == null || typeof parsed !== "object" || Array.isArray(parsed)) return null
    const err = (parsed as Record<string, unknown>).error
    if (typeof err !== "string") return null
    const msg = err.trim()
    return msg.length > 0 ? msg : null
  } catch {
    return null
  }
}

export function isToolResultFailed(status?: string, output?: string): boolean {
  if (status === "error") return true
  return parseToolResultError(output) != null
}
