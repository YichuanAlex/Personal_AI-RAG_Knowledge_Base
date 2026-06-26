import type { Part as PartType, ToolPart } from "../shared/sdk/client"
import type { UiI18nKey, UiI18nParams } from "../shared/types/i18n"
import { PathUtil } from "../shared/agutils/PathUtil"
import { PartUtils } from "./PartUtils"
import { SURFACE_TIMELINE_TOOLS } from "./turnActivitySummary"

export type TurnCurrentActionIcon =
  | "magnifying-glass"
  | "glasses"
  | "mcp"
  | "code-lines"
  | "paper-clip"
  | "window-cursor"

export type TurnCurrentAction = {
  partId: string
  icon: TurnCurrentActionIcon
  statusText: string
  detailText?: string
}

type FlatItem = { messageID: string; part: PartType }

type ActionTranslate = (key: UiI18nKey, params?: UiI18nParams) => string

const SKIPPED_TOOLS = new Set(["todo_get", "plan_enter", "plan_exit", "mcp_status"])

function getToolInput(part: ToolPart): Record<string, unknown> {
  return (part as { input?: Record<string, unknown> }).input ?? {}
}

function pathBasename(input: Record<string, unknown>): string | undefined {
  const raw = input.filePath ?? input.path
  if (typeof raw !== "string" || !raw.trim()) return undefined
  return PathUtil.getFilename(raw)
}

function isProcessTool(part: ToolPart): boolean {
  if (SURFACE_TIMELINE_TOOLS.has(part.tool)) return false
  if (SKIPPED_TOOLS.has(part.tool)) return false
  return true
}

export function isActiveToolPart(part: PartType): boolean {
  if (part.type !== "tool") return false
  const tp = part as ToolPart
  if (!isProcessTool(tp)) return false
  const status = tp.state?.status
  if (status === "pending" || status === "running") return true
  if (status === "completed" || status === "error") return false
  return true
}

export function findLatestActiveToolPart(items: FlatItem[]): ToolPart | undefined {
  for (let i = items.length - 1; i >= 0; i--) {
    const part = items[i]?.part
    if (part?.type !== "tool") continue
    const tp = part as ToolPart
    if (!isProcessTool(tp)) continue
    if (isActiveToolPart(tp)) return tp
  }
  return undefined
}

export function buildTurnCurrentAction(
  part: ToolPart,
  t: ActionTranslate,
): TurnCurrentAction {
  const input = getToolInput(part)
  const tool = part.tool

  if (tool === "read") {
    const name = pathBasename(input) ?? t("ui.sessionTurn.currentAction.fileFallback")
    return {
      partId: part.id,
      icon: "glasses",
      statusText: t("ui.sessionTurn.currentAction.reading", { target: name }),
      detailText: typeof (input.filePath ?? input.path) === "string"
        ? String(input.filePath ?? input.path)
        : undefined,
    }
  }

  if (tool === "glob" || tool === "grep" || tool === "list") {
    const target =
      (typeof input.pattern === "string" && input.pattern)
      || (typeof input.path === "string" && input.path)
      || t("ui.sessionTurn.currentAction.searchFallback")
    return {
      partId: part.id,
      icon: "magnifying-glass",
      statusText: t("ui.sessionTurn.currentAction.searching", { target }),
    }
  }

  if (
    tool === "write" ||
    tool === "write_begin" ||
    tool === "write_content" ||
    tool === "edit" ||
    tool === "apply_patch" ||
    tool === "patch" ||
    tool === "multiedit"
  ) {
    const name = pathBasename(input) ?? t("ui.sessionTurn.currentAction.fileFallback")
    return {
      partId: part.id,
      icon: "window-cursor",
      statusText: t("ui.sessionTurn.currentAction.writing", { target: name }),
    }
  }

  if (tool === "bash") {
    const cmd = input.command ?? input.cmd
    const preview = typeof cmd === "string" ? cmd.split("\n")[0]?.trim().slice(0, 72) : undefined
    return {
      partId: part.id,
      icon: "code-lines",
      statusText: t("ui.sessionTurn.currentAction.runningCommand"),
      detailText: preview,
    }
  }

  if (tool === "skill") {
    const name =
      (typeof input.name === "string" && input.name)
      || (typeof input.skill === "string" && input.skill)
      || tool
    return {
      partId: part.id,
      icon: "paper-clip",
      statusText: t("ui.sessionTurn.currentAction.skill", { name }),
    }
  }

  if (PartUtils.isMcpTool(part as PartType)) {
    const server = PartUtils.getMcpServer(part as PartType) ?? "MCP"
    return {
      partId: part.id,
      icon: "mcp",
      statusText: t("ui.sessionTurn.currentAction.callingServer", { server }),
      detailText: tool,
    }
  }

  return {
    partId: part.id,
    icon: "mcp",
    statusText: t("ui.sessionTurn.currentAction.tool", { tool }),
  }
}

export function resolveTurnCurrentAction(
  items: FlatItem[],
  t: ActionTranslate,
): TurnCurrentAction | undefined {
  const part = findLatestActiveToolPart(items)
  if (!part) return undefined
  return buildTurnCurrentAction(part, t)
}
