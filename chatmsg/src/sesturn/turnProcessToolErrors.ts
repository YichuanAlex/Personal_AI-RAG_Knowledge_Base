import type { ToolPart } from "../shared/sdk/client"
import type { ProcessPartErrorMap } from "./turnProcessPartErrorContext"
import type { SessionDataStore } from "../session/SessionDataContext"
import type { UiI18nKey, UiI18nParams } from "../shared/types/i18n"
import { parseToolResultError } from "../msgpart/tools/shared/toolResultError"
import {
  describeSurfaceFormIssue,
  resolveSurfaceToolFormId,
} from "./turnSurfaceErrors"
import { getSurfaceFormIdIssue } from "../shared/a2ui/surfaceToolFormId"

const SURFACE_TOOLS = new Set(["await_surface", "display_surface"])

type ProcessErrorTranslator = (key: UiI18nKey, params?: UiI18nParams) => string

export function resolveToolPartProcessError(
  tp: ToolPart,
  store: SessionDataStore,
  t: ProcessErrorTranslator,
): string | undefined {
  const status = tp.state?.status
  const stateOutput = tp.state && "output" in tp.state ? tp.state.output : undefined
  const embedded = parseToolResultError(stateOutput)

  if (status === "error") {
    const fromState = (tp.state as { error?: string } | undefined)?.error?.trim()
    if (fromState) return fromState.replace(/^Error:\s*/, "")
    if (embedded) return embedded
  }

  // 已完成工具不再从 output JSON 推断 error：后端含 error 键时会置 status=error；
  // 否则 completed + output 内嵌 JSON 文件内容可能被误判（如文件本身是 {"error":...} 结构）。
  if (status !== "completed" && embedded) return embedded

  if (SURFACE_TOOLS.has(tp.tool)) {
    if (status === "pending" || status === "running") return undefined
    const resolved = resolveSurfaceToolFormId(tp, store)
    const kind = getSurfaceFormIdIssue(resolved)
    if (kind) {
      return describeSurfaceFormIssue({ tool: tp.tool, formId: resolved, kind }, t)
    }
  }

  return undefined
}

export function buildProcessPartErrorSeed(
  items: { part: { id: string; type: string } & ToolPart }[],
  store: SessionDataStore,
  t: ProcessErrorTranslator,
): ProcessPartErrorMap {
  const map: ProcessPartErrorMap = {}
  for (const { part } of items) {
    if (part.type !== "tool") continue
    const msg = resolveToolPartProcessError(part as ToolPart, store, t)
    if (msg) map[part.id] = msg
  }
  return map
}
