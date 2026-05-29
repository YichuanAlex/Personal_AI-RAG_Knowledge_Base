import type {
  FilePart,
  Part as PartType,
  ReasoningPart,
  TextPart,
  ToolPart,
} from "../shared/sdk/client"
import type { UiI18nKey, UiI18nParams } from "../shared/types/i18n"
import type { ReasoningDisplay } from "./ViewProps"

/** i18n 翻译函数类型（与 useI18n 的 t 一致） */
export type TurnTranslator = (key: UiI18nKey, params?: UiI18nParams) => string

/**
 * 路线 1：可被合并展示的「上下文收集类」工具
 *
 * 连续的 read/glob/grep/list 在时间线上聚合为一个 ContextToolGroup 卡片，
 * 避免大量"我读了这个文件、又搜了那个目录"的噪音占用 turn 高度。
 */
export const CONTEXT_GROUP_TOOLS: ReadonlySet<string> = new Set(["read", "glob", "grep", "list"])

/** 命中 CONTEXT_GROUP_TOOLS 的 tool part 别名（运行时仍是 ToolPart，仅用于类型收窄） */
export type ContextToolPart = ToolPart

/** 路线 1 时间线中默认隐藏的工具（不参与渲染、也不计入可见数） */
export const HIDDEN_TOOLS: ReadonlySet<string> = new Set(["todo_get"])

/**
 * agentrt/backend 已知的内置工具名集合
 *
 * 用于 `isMcpTool` 的启发式兜底——当 part.metadata 没有 `kind: "mcp"` 标签
 * （例如本次重构上线前的历史会话 part），则把"不在白名单内"的工具名视为 MCP 工具。
 *
 * 维护说明：当 backend `agent/tools/**` 增加新内置工具时，需同步追加到此集合。
 * 标签写入逻辑见 `backend/src/agent/session/prompt/one/ToolCallHandler.ts.handleInputStart`。
 */
export const BUILTIN_TOOLS: ReadonlySet<string> = new Set([
  // fs
  "read", "list", "glob", "grep", "edit", "write", "apply_patch", "patch", "multiedit", "code_search",
  // shell
  "bash",
  // agent
  "task", "todo_add", "todo_get", "skill", "plan_enter", "plan_exit",
  "await_surface", "ask_question", "lsp", "db_query", "batch", "mcp_status",
  // net
  "webfetch", "websearch",
  // memory
  "memory_search", "memory_get", "memory_write", "memory_append",
])

/**
 * 会话轮次中与 Part 相关的纯函数工具
 *
 * 负责从工具/reasoning/text 等 part 推导 UI 状态文案、附件判断及 assistant 文本合并，
 * 无 Solid 依赖，便于单测与模型层复用。
 *
 * 核心功能：
 * - 从 part 推导进行中文案（computeStatusFromPart）
 * - 判断是否为图片/PDF 附件（isAttachment）
 * - 数组引用相等比较（same）
 */
export class PartUtils {
  /**
   * 根据当前 part 类型与内容推导「进行中」状态展示文案
   *
   * @param part - 当前关注的 part，可能为空
   * @param t - 翻译函数
   * @returns 状态文案；无法映射时返回 undefined
   */
  static computeStatusFromPart(part: PartType | undefined, t: TurnTranslator): string | undefined {
    if (!part) return undefined

    if (part.type === "tool") {
      switch (part.tool) {
        case "task":
          return t("ui.sessionTurn.status.delegating")
        case "todo_add":
        case "todo_get":
          return t("ui.sessionTurn.status.planning")
        case "read":
          return t("ui.sessionTurn.status.gatheringContext")
        case "list":
        case "grep":
        case "glob":
          return t("ui.sessionTurn.status.searchingCodebase")
        case "webfetch":
          return t("ui.sessionTurn.status.searchingWeb")
        case "edit":
        case "write":
          return t("ui.sessionTurn.status.makingEdits")
        case "bash":
          return t("ui.sessionTurn.status.runningCommands")
        default:
          return undefined
      }
    }
    if (part.type === "reasoning") {
      const text = part.text ?? ""
      const match = text.trimStart().match(/^\*\*(.+?)\*\*/)
      if (match) return t("ui.sessionTurn.status.thinkingWithTopic", { topic: match[1].trim() })
      return t("ui.sessionTurn.status.thinking")
    }
    if (part.type === "text") {
      return t("ui.sessionTurn.status.gatheringThoughts")
    }
    return undefined
  }

  /**
   * 引用级数组相等（用于 createMemo equals）
   *
   * @param a - 数组 a
   * @param b - 数组 b
   * @returns 是否同引用或逐元素严格相等
   */
  static same<T>(a: readonly T[], b: readonly T[]): boolean {
    if (a === b) return true
    if (a.length !== b.length) return false
    return a.every((x, i) => x === b[i])
  }

  /**
   * 是否为需要单独展示在附件区的文件 part（图片、PDF 或 Office 文档）
   */
  static isAttachment(part: PartType | undefined): boolean {
    if (part?.type !== "file") return false
    const mime = (part as FilePart).mime ?? ""
    return (
      mime.startsWith("image/") ||
      mime === "application/pdf" ||
      mime === "application/vnd.openxmlformats-officedocument.presentationml.presentation" ||
      mime === "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" ||
      mime === "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    )
  }

  /**
   * 是否为「上下文收集」类工具（read/glob/grep/list）
   *
   * 路线 1 时间线上连续命中此判定的 tool part 会被合并为一个 ContextToolGroup 卡片。
   */
  static isContextGroupTool(part: PartType | undefined): part is ContextToolPart {
    if (part?.type !== "tool") return false
    return CONTEXT_GROUP_TOOLS.has((part as ToolPart).tool)
  }

  /**
   * 是否为「MCP 外部工具」调用
   *
   * 主路径：后端 ToolCallHandler.handleInputStart 据 ResolveTools 给出的 mcpToolMap
   * 给 part 顶层 metadata 写入 `{ kind: 'mcp', mcpServer: <server> }`。
   *
   * 兜底（历史会话兼容）：若 metadata 缺失，按"不在 BUILTIN_TOOLS 白名单内"判定。
   * 这一兜底覆盖本次重构上线之前已经写入的旧 part，避免老会话 MCP 调用展示成裸列表。
   */
  static isMcpTool(part: PartType | undefined): part is ContextToolPart {
    if (part?.type !== "tool") return false
    const meta = (part as ToolPart).metadata as { kind?: string } | undefined
    if (meta?.kind === "mcp") return true
    const tool = (part as ToolPart).tool
    return !BUILTIN_TOOLS.has(tool)
  }

  /**
   * 取出 MCP 工具所属的 server 名
   *
   * 优先取 `metadata.mcpServer`（路线 1 后端写入路径）；缺失时按
   * `<sanitizedClient>_<sanitizedTool>` 启发——截至首个 `_` 之前的部分作为 server。
   * 兜底场景下解析失败（工具名不含 `_`）返回 undefined。
   */
  static getMcpServer(part: PartType | undefined): string | undefined {
    if (!PartUtils.isMcpTool(part)) return undefined
    const meta = (part as ToolPart).metadata as { mcpServer?: string } | undefined
    if (typeof meta?.mcpServer === "string" && meta.mcpServer.length > 0) return meta.mcpServer
    const name = (part as ToolPart).tool
    const idx = name.indexOf("_")
    if (idx <= 0) return undefined
    return name.slice(0, idx)
  }

  /**
   * 路线 1：判断某个 part 在时间线上是否「应可见」
   *
   * AssistantTimelineView 渲染过滤、ThinkingShimmer
   * 的「visibleCount」都依赖此判定，保证渲染与可见数推断口径一致。
   *
   * 注意：'auto-collapse' 模式下「已结束」的 reasoning 仍视为可见——只是改用
   * ReasoningCollapsedView 折叠摘要呈现，而非 hidden 完全过滤。
   *
   * @param part 待判定 part
   * @param reasoningDisplay reasoning 显示模式
   */
  static isVisibleAssistantPart(
    part: PartType | undefined,
    reasoningDisplay: ReasoningDisplay,
  ): boolean {
    if (!part) return false
    if (part.type === "tool") {
      const tool = (part as ToolPart).tool
      return !HIDDEN_TOOLS.has(tool)
    }
    if (part.type === "text") return ((part as TextPart).text ?? "").length > 0
    if (part.type === "reasoning") {
      const r = part as ReasoningPart
      if (!r.text?.trim()) return false
      if (reasoningDisplay === "hidden") return false
      return true
    }
    if (part.type === "step-start" || part.type === "step-finish") return false
    return true
  }

  /** 无 `time.end` 时首次进入折叠摘要用「当下」冻结时长，避免流式阶段秒数持续跳动 */
  private static reasoningDurationFreezeEnd = new Map<string, number>()

  /**
   * 路线 1：计算 reasoning 已运行的秒数（向上取整，至少 1）
   *
   * - 已结束：end - start
   * - 流式中且无 end：用冻结时间（仅折叠视图会调用，代表「转入摘要时的时长」）
   */
  static reasoningDurationSeconds(part: ReasoningPart | undefined): number {
    if (!part?.time?.start) return 0
    if (part.time.end) {
      PartUtils.reasoningDurationFreezeEnd.delete(part.id)
      const ms = Math.max(0, part.time.end - part.time.start)
      return Math.max(1, Math.ceil(ms / 1000))
    }
    let end = PartUtils.reasoningDurationFreezeEnd.get(part.id)
    if (end === undefined) {
      end = Date.now()
      PartUtils.reasoningDurationFreezeEnd.set(part.id, end)
    }
    const ms = Math.max(0, end - part.time.start)
    return Math.max(1, Math.ceil(ms / 1000))
  }

  /**
   * 路线 1：从 reasoning 文本里抽取一个简短的小标题（用于 ThinkingShimmer 在 reasoningDisplay='hidden' 模式下展示）
   *
   * 提取顺序：第一行加粗短语 → 一级 ATX 标题 → setext 标题。
   */
  static extractReasoningHeading(text: string | undefined): string | undefined {
    if (!text) return undefined
    const md = text.replace(/\r\n?/g, "\n")
    const clean = (s: string) =>
      s
        .replace(/`([^`]+)`/g, "$1")
        .replace(/\[([^\]]+)\]\([^)]+\)/g, "$1")
        .replace(/[*_~]+/g, "")
        .trim()

    const strong = md.match(/^\s*(?:\*\*|__)(.+?)(?:\*\*|__)\s*$/m)
    if (strong?.[1]) {
      const v = clean(strong[1])
      if (v) return v
    }

    const atx = md.match(/^\s{0,3}#{1,6}[ \t]+(.+?)(?:[ \t]+#+[ \t]*)?$/m)
    if (atx?.[1]) {
      const v = clean(atx[1])
      if (v) return v
    }

    const setext = md.match(/^([^\n]+)\n(?:=+|-+)\s*$/m)
    if (setext?.[1]) {
      const v = clean(setext[1])
      if (v) return v
    }
    return undefined
  }

  }
