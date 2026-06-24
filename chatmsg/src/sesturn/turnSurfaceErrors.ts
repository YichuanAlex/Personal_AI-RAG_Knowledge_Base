import type { ToolPart } from "../shared/sdk/client"
import type { SessionDataStore } from "../session/SessionDataContext"
import type { UiI18nKey, UiI18nParams } from "../shared/types/i18n"
import {
  getSurfaceFormIdIssue,
  pickA2uiToolFormId,
  type SurfaceFormIdIssueKind,
} from "../shared/a2ui/surfaceToolFormId"
import { resolveToolPartMetadata } from "./turnDeliverables"

const SURFACE_TOOLS = new Set(["await_surface", "display_surface"])

export type SurfaceFormIssue = {
  tool: string
  formId?: string
  kind: SurfaceFormIdIssueKind
}

function findPendingPayloadFormId(store: SessionDataStore, tp: ToolPart): string | undefined {
  const meta = resolveToolPartMetadata(tp)
  const input = (tp as { input?: { __callID?: string } }).input
  const callID = meta.callID ?? input?.__callID
  const buckets = store.surface
  if (!buckets || !callID) return undefined
  for (const list of Object.values(buckets)) {
    for (const req of list) {
      if (req.tool?.callID === callID) {
        const fid = req.payload?.formId
        if (typeof fid === "string" && fid.trim()) return fid.trim()
      }
    }
  }
  return undefined
}

/** 从 tool part + interact store 解析用于拉取模板的 formId */
export function resolveSurfaceToolFormId(tp: ToolPart, store?: SessionDataStore): string | undefined {
  if (!SURFACE_TOOLS.has(tp.tool)) return undefined
  const meta = resolveToolPartMetadata(tp)
  const input = (tp as { input?: { formId?: string; surfaceId?: string; __callID?: string } }).input

  const fromInput = pickA2uiToolFormId(input?.formId, input?.surfaceId)
  if (fromInput && !getSurfaceFormIdIssue(fromInput)) return fromInput

  const fromPayload = store ? findPendingPayloadFormId(store, tp) : undefined
  if (fromPayload && !getSurfaceFormIdIssue(fromPayload)) return fromPayload

  const fromMeta = typeof meta.surfaceId === "string" ? meta.surfaceId.trim() : ""
  if (fromMeta && !getSurfaceFormIdIssue(fromMeta)) return fromMeta

  return fromInput ?? fromPayload ?? (fromMeta || undefined)
}

export function describeSurfaceFormIssue(
  issue: SurfaceFormIssue,
  t: (key: UiI18nKey, params?: UiI18nParams) => string,
): string {
  if (issue.kind === "missing") {
    return t("ui.sessionTurn.surface.error.missing")
  }
  return t("ui.sessionTurn.surface.error.placeholder", {
    formId: issue.formId ?? "unknown",
  })
}

export function collectSurfaceFormIssues(
  items: { part: { type: string } & ToolPart }[],
  store: SessionDataStore,
  sessionID: string,
): SurfaceFormIssue[] {
  if (!sessionID) return []
  const issues: SurfaceFormIssue[] = []

  for (const { part } of items) {
    if (part.type !== "tool" || !SURFACE_TOOLS.has(part.tool)) continue
    const tp = part as ToolPart
    const status = tp.state?.status
    if (status === "pending" || status === "running") continue

    const resolved = resolveSurfaceToolFormId(tp, store)
    const kind = getSurfaceFormIdIssue(resolved)
    if (!kind) continue

    issues.push({
      tool: tp.tool,
      formId: resolved,
      kind,
    })
  }

  return issues
}
