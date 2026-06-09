import { parseToolResultError } from "./toolResultError"

export type ToolPartDismissError = { kind: "dismiss"; body: string }
export type ToolPartCriticalError = { kind: "critical"; body: string; title?: string }
export type ToolPartError = ToolPartDismissError | ToolPartCriticalError

type TranslateFn = (key: string, params?: Record<string, string | number>) => string

export function resolveToolPartError(params: {
  status?: string
  error?: string
  output?: string
  messageError?: string
  toolName: string
  translate: TranslateFn
}): ToolPartError | null {
  const { status, error, output, messageError, toolName, translate: t } = params
  const embeddedError = parseToolResultError(output)

  if (status !== "error" || !error) {
    if (embeddedError) return { kind: "critical", body: embeddedError }
    return null
  }

  const errorStr = error.replace("Error: ", "")
  const isDismiss = errorStr.startsWith("SurfaceRejected") || errorStr.startsWith("QuestionRejected")
  if (isDismiss) {
    return { kind: "dismiss", body: t("ui.surface.dismissed") }
  }

  const ctx = messageError ?? errorStr
  if (ctx.includes("Stream chunk timed out")) {
    return { kind: "critical", body: t("ui.error.streamTimeout", { tool: toolName }) }
  }
  if (ctx.includes("rate limit") || ctx.includes("RateLimitError")) {
    return { kind: "critical", body: t("ui.error.rateLimit", { tool: toolName }) }
  }
  if (ctx.includes("connection") || ctx.includes("network") || ctx.includes("NetworkError")) {
    return { kind: "critical", body: t("ui.error.networkError", { tool: toolName }) }
  }
  if (errorStr.includes("AbortError") || errorStr.includes("aborted")) {
    return { kind: "critical", body: t("ui.error.operationCancelled") }
  }

  const [title, ...rest] = errorStr.split(": ")
  if (title && title.length < 30 && rest.length > 0) {
    return { kind: "critical", title, body: errorStr }
  }
  if (ctx.trim()) return { kind: "critical", body: ctx.trim() }
  return { kind: "critical", body: t("ui.error.toolUnavailable", { tool: toolName }) }
}
