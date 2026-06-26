import { PathUtil } from "../../shared/agutils/PathUtil"
import type { I18nLike } from "../../shared/types/i18n"
import { TASK_TOOL_TITLE, formatSubagentParamLabel } from "../tools/interact/resolveSubagentLabel"

/** 工具条展示用图标与文案 */
export type ToolInfo = {
  icon: string
  title: string
  subtitle?: string
}

function fileSubtitle(input: { filePath?: string }): string | undefined {
  return input.filePath ? PathUtil.getFilename(input.filePath) : undefined
}

/**
 * 内置工具名的展示元信息（与 agt2java @Tool name 对齐）。
 *
 * 主消息流渲染走 ToolRegistry 专用组件；此处供 Task 子工具摘要、无专用组件时的兜底等。
 */
export class PartToolInfo {
  static get(tool: string, input: any = {}, i18n: I18nLike): ToolInfo {
    const t = i18n.t.bind(i18n)
    switch (tool) {
      // ── fs / shell ──
      case "read":
        return { icon: "glasses", title: t("ui.tool.read"), subtitle: fileSubtitle(input) }
      case "list":
        return {
          icon: "bullet-list",
          title: t("ui.tool.list"),
          subtitle: input.path ? PathUtil.getFilename(input.path) : undefined,
        }
      case "glob":
        return { icon: "magnifying-glass-menu", title: t("ui.tool.glob"), subtitle: input.pattern }
      case "grep":
        return { icon: "magnifying-glass-menu", title: t("ui.tool.grep"), subtitle: input.pattern }
      case "bash":
        return { icon: "console", title: t("ui.tool.shell"), subtitle: input.description }
      case "edit":
        return { icon: "code-lines", title: t("ui.tool.edit"), subtitle: fileSubtitle(input) }
      case "write":
        return { icon: "code-lines", title: t("ui.tool.write"), subtitle: fileSubtitle(input) }
      case "write_begin":
        return { icon: "code-lines", title: t("ui.tool.writeBegin"), subtitle: fileSubtitle(input) }
      case "write_content":
        return { icon: "code-lines", title: t("ui.tool.writeContent"), subtitle: fileSubtitle(input) }
      case "multiedit":
        return { icon: "code-lines", title: t("ui.tool.multiedit"), subtitle: fileSubtitle(input) }
      case "apply_patch":
      case "patch":
        return {
          icon: "code-lines",
          title: t("ui.tool.patch"),
          subtitle: input.files?.length
            ? `${input.files.length} ${t(input.files.length > 1 ? "ui.common.file.other" : "ui.common.file.one")}`
            : fileSubtitle(input),
        }

      // ── net / search ──
      case "webfetch":
        return { icon: "window-cursor", title: t("ui.tool.webfetch"), subtitle: input.url }
      case "websearch":
        return { icon: "mcp", title: t("ui.tool.websearch"), subtitle: input.query }
      case "code_search":
        return { icon: "mcp", title: t("ui.tool.codesearch"), subtitle: input.query }

      // ── memory ──
      case "memory_get":
        return {
          icon: "mcp",
          title: t("ui.tool.memoryGet"),
          subtitle: input.path ?? input.directory,
        }
      case "memory_append":
        return {
          icon: "mcp",
          title: t("ui.tool.memoryAppend"),
          subtitle: input.path ?? input.directory,
        }
      case "memory_write":
        return {
          icon: "mcp",
          title: t("ui.tool.memoryWrite"),
          subtitle: input.path ?? input.directory,
        }
      case "memory_search":
        return { icon: "mcp", title: t("ui.tool.memorySearch"), subtitle: input.query }
      case "memory_list":
        return {
          icon: "mcp",
          title: t("ui.tool.memoryList"),
          subtitle: input.directory,
        }

      // ── agent / todo / plan ──
      case "task":
        return {
          icon: "task",
          title: TASK_TOOL_TITLE,
          subtitle: formatSubagentParamLabel(input),
        }
      case "batch":
        return { icon: "mcp", title: t("ui.tool.batch") }
      case "todo_add":
        return { icon: "checklist", title: t("ui.tool.todos") }
      case "todo_get":
        return { icon: "checklist", title: t("ui.tool.todos.read") }
      case "plan_enter":
        return { icon: "task", title: t("ui.tool.planEnter") }
      case "plan_exit":
        return { icon: "task", title: t("ui.tool.planExit") }
      case "skill":
        return { icon: "task", title: t("ui.tool.skill"), subtitle: input.name }

      // ── interact ──
      case "ask_question":
      case "question":
        return { icon: "bubble-5", title: t("ui.tool.askQuestion") }
      case "await_surface":
        return { icon: "bubble-5", title: t("ui.tool.awaitSurface") }
      case "display_surface":
        return {
          icon: "bubble-5",
          title: t("ui.tool.displaySurface"),
          subtitle: input.header,
        }

      // ── runtime / misc ──
      case "mcp_status":
        return { icon: "mcp", title: t("ui.tool.mcpStatus") }
      case "lsp":
        return {
          icon: "code-lines",
          title: t("ui.tool.lsp"),
          subtitle: input.operation ?? input.filePath,
        }
      case "db_query":
        return { icon: "mcp", title: t("ui.tool.dbQuery"), subtitle: input.sql }
      case "db_status":
        return { icon: "mcp", title: t("ui.tool.dbStatus"), subtitle: input.datasource }
      case "db_schema":
        return { icon: "mcp", title: t("ui.tool.dbSchema"), subtitle: input.action ?? input.query }
      case "db_help":
        return { icon: "mcp", title: t("ui.tool.dbHelp"), subtitle: input.table ?? input.domain }
      case "invalid":
        return { icon: "mcp", title: t("ui.tool.invalid") }

      default:
        return { icon: "mcp", title: tool }
    }
  }
}
