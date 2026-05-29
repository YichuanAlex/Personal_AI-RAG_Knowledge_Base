import type { Part, ToolPart, TextPart, Message } from "../shared/sdk"

/**
 * SQL 提取器
 *
 * 从会话消息中提取成功执行的 SQL 查询，支持三种来源：
 * 1. 内置 db_query 工具（直连 SQL Server）
 * 2. MCP pmis-ontology_db_query / pmis-ontology_execute_query（本体服务执行 SQL）
 * 3. 旧版 bash 工具（通过 db_connection 二进制执行）
 * 以及 text part markdown 代码块的回退机制。
 *
 * 核心功能：
 * - extractSqlFromDbQueryTool: 从 db_query / pmis-ontology_db_query / pmis-ontology_execute_query 提取 SQL
 * - parseSqlFromBashCommand: 从 bash 命令中提取 SQL（多种格式）
 * - extractSqlFromTextParts: 从 text parts 的 markdown 代码块中回退提取 SQL
 * - extractSqlFromTurn / extractSqlFromSession: 对外入口
 */

// ─── db_query / MCP 工具提取 ──────────────────────────────────

/** 可直接提取 SQL 的工具名称集合 */
const DB_QUERY_TOOLS = new Set(["db_query", "pmis-ontology_db_query", "pmis-ontology_execute_query"])

/**
 * 从 db_query、pmis-ontology_db_query 或 pmis-ontology_execute_query 工具的 input 中提取 SQL
 *
 * 这些工具的 input 格式为 { sql: "SELECT ..." }，
 * 只提取执行成功（status=completed）的 SQL。
 */
function extractSqlFromDbQueryTool(tool: ToolPart): string | undefined {
  if (!DB_QUERY_TOOLS.has(tool.tool)) return undefined
  if (tool.state.status !== "completed") return undefined
  const input = tool.state.input
  if (!input || typeof input.sql !== "string") return undefined
  const sql = input.sql.trim()
  return sql || undefined
}

// ─── bash 工具提取（旧版兼容） ──────────────────────────────────

/** 从带引号的字符串中提取内容（支持 " 和 ' 包裹），处理 \ 转义 */
function extractQuoted(str: string, startIndex: number): { value: string; end: number } | undefined {
  const quote = str[startIndex]
  if (quote !== '"' && quote !== "'") return undefined

  let result = ""
  let escaped = false
  for (let i = startIndex + 1; i < str.length; i++) {
    const ch = str[i]
    if (escaped) {
      result += ch
      escaped = false
      continue
    }
    if (ch === "\\") {
      escaped = true
      continue
    }
    if (ch === quote) return { value: result, end: i }
    result += ch
  }
  return { value: result, end: str.length }
}

/** 从 bash 命令中提取 -sql "..." 或 --sql "..." 标志后的 SQL */
function parseSqlFlag(command: string): string | undefined {
  const idx = command.indexOf("-sql ")
  if (idx === -1) return undefined

  const after = command.slice(idx + 5).trimStart()
  if (!after) return undefined

  // $'...' ANSI-C quoting
  if (after.startsWith("$'")) {
    const quoted = extractQuoted(after, 1)
    return quoted?.value
  }

  const quoted = extractQuoted(after, 0)
  if (quoted) return quoted.value

  const end = after.indexOf(" ")
  return end === -1 ? after : after.slice(0, end)
}

/** 从 echo/printf 管道命令中提取 SQL: echo "SQL" | ./db_connection ... */
function parsePipedSql(command: string): string | undefined {
  const pipeIdx = command.indexOf("|")
  if (pipeIdx === -1) return undefined

  const afterPipe = command.slice(pipeIdx + 1).trim()
  if (!afterPipe.includes("db_connection")) return undefined

  const beforePipe = command.slice(0, pipeIdx).trim()

  const echoMatch = beforePipe.match(/^(?:echo|printf)\s+(-[eEnE]+\s+)?/)
  if (!echoMatch) return undefined

  const rest = beforePipe.slice(echoMatch[0].length).trimStart()
  const quoted = extractQuoted(rest, 0)
  if (quoted) return quoted.value

  if (rest.startsWith("$'")) {
    const q = extractQuoted(rest, 1)
    return q?.value
  }

  return rest
}

/** 从 heredoc 命令中提取 SQL: ./db_connection ... <<'EOF'\nSQL\nEOF */
function parseHeredocSql(command: string): string | undefined {
  if (!command.includes("db_connection")) return undefined

  const heredocMatch = command.match(/<<-?\s*'?(\w+)'?\s*\n([\s\S]*?)\n\1(?:\s|$)/)
  if (!heredocMatch) return undefined
  return heredocMatch[2]?.trim()
}

/** 从 bash 命令字符串中提取 SQL，依次尝试多种格式 */
function parseSqlFromBashCommandImpl(command: string): string | undefined {
  return parseSqlFlag(command) ?? parsePipedSql(command) ?? parseHeredocSql(command)
}

/** bash 工具执行成功：status=completed 且退出码为 0（或无退出码记录则视为成功） */
function isBashSuccess(tool: ToolPart): boolean {
  if (tool.state.status !== "completed") return false
  const exit = (tool.state as { metadata?: { exit?: unknown } }).metadata?.exit
  return exit === undefined || exit === null || exit === 0
}

// ─── text 代码块回退 ──────────────────────────────────────────

/** 判断字符串是否看起来像 SQL 查询 */
function looksLikeSql(text: string): boolean {
  const trimmed = text.trim().toUpperCase()
  return /^(SELECT|WITH|INSERT|UPDATE|DELETE|MERGE|EXEC|EXECUTE)\b/.test(trimmed)
}

/**
 * 从 text parts 的 markdown sql 代码块中提取 SQL（回退策略）
 *
 * 当 tool 调用解析无法提取 SQL 时，尝试从 LLM 输出的 markdown 中找 ```sql 代码块
 */
function extractSqlFromTextParts(parts: Part[]): string[] {
  const sqls: string[] = []
  const codeBlockRe = /```(?:sql|SQL)\s*\n([\s\S]*?)```/g
  for (const part of parts) {
    if (part.type !== "text") continue
    const text = (part as TextPart).text
    if (!text) continue
    let match: RegExpExecArray | null
    while ((match = codeBlockRe.exec(text)) !== null) {
      const sql = match[1]?.trim()
      if (sql && looksLikeSql(sql)) sqls.push(sql)
    }
  }
  return sqls
}

// ─── 主提取逻辑 ──────────────────────────────────────────────

/**
 * 从一组 parts 中提取所有成功执行的 SQL
 *
 * 优先级：
 * 1. db_query / pmis-ontology_db_query 工具（直接取 input.sql）
 * 2. bash 工具（解析命令中的 SQL，需退出码为 0）
 * 3. text 代码块回退（仅在前两种均无结果时使用）
 */
function extractSqlFromPartsImpl(parts: Part[]): string[] {
  const sqls: string[] = []
  let hasToolWithSql = false

  for (const part of parts) {
    if (part.type !== "tool") continue
    const tool = part as ToolPart

    // 优先级 1: db_query / MCP db_query 工具
    const dbSql = extractSqlFromDbQueryTool(tool)
    if (dbSql) {
      hasToolWithSql = true
      sqls.push(dbSql)
      continue
    }

    // 优先级 2: bash 工具（旧版兼容）
    if (tool.tool === "bash") {
      const cmd =
        tool.state.status === "completed" ? (tool.state.input?.command as string | undefined) : undefined
      if (typeof cmd !== "string") continue
      const sql = parseSqlFromBashCommandImpl(cmd)
      if (!sql) continue
      hasToolWithSql = true
      if (isBashSuccess(tool)) sqls.push(sql)
    }
  }

  if (sqls.length > 0) return sqls

  // 有工具 SQL 调用但全部失败 → 不回退到 text；无任何工具 SQL → 回退到 text 代码块
  if (hasToolWithSql) return sqls
  return extractSqlFromTextParts(parts)
}

/** 提取整个会话中所有消息的 SQL */
function extractSqlFromSessionImpl(
  messages: Message[],
  getParts: (messageID: string) => Part[] | undefined,
): string[] {
  const sqls: string[] = []
  const seen = new Set<string>()
  for (const msg of messages) {
    if (msg.role !== "assistant") continue
    const parts = getParts(msg.id)
    if (!parts) continue
    for (const sql of extractSqlFromPartsImpl(parts)) {
      if (seen.has(sql)) continue
      seen.add(sql)
      sqls.push(sql)
    }
  }
  return sqls
}

/** 提取单个 turn（指定用户消息对应的助手消息们）中的 SQL */
function extractSqlFromTurnImpl(
  assistantMessages: Message[],
  getParts: (messageID: string) => Part[] | undefined,
): string[] {
  const sqls: string[] = []
  const seen = new Set<string>()
  for (const msg of assistantMessages) {
    const parts = getParts(msg.id)
    if (!parts) continue
    for (const sql of extractSqlFromPartsImpl(parts)) {
      if (seen.has(sql)) continue
      seen.add(sql)
      sqls.push(sql)
    }
  }
  return sqls
}

/**
 * SQL 提取门面类
 *
 * 负责按统一类接口暴露 SQL 提取能力，覆盖命令行、工具调用与文本回退三类来源。
 *
 * 核心功能：
 * - 从 bash 命令提取 SQL
 * - 从 parts 提取 SQL
 * - 从会话或 turn 聚合 SQL
 */
export class SqlExtractor {
  /**
   * 从 bash 命令文本提取 SQL
   *
   * @param command - bash 命令文本
   * @returns 提取出的 SQL；未命中则返回 undefined
   */
  static parseSqlFromBashCommand(command: string): string | undefined {
    return parseSqlFromBashCommandImpl(command)
  }

  /**
   * 从消息 parts 中提取 SQL
   *
   * @param parts - 消息分片
   * @returns SQL 列表
   */
  static extractSqlFromParts(parts: Part[]): string[] {
    // 统一执行“工具优先、文本回退”的优先级策略
    return extractSqlFromPartsImpl(parts)
  }

  /**
   * 从会话消息集合提取 SQL
   *
   * @param messages - 会话消息
   * @param getParts - 根据消息 ID 获取分片
   * @returns 去重后的 SQL 列表
   */
  static extractSqlFromSession(
    messages: Message[],
    getParts: (messageID: string) => Part[] | undefined,
  ): string[] {
    return extractSqlFromSessionImpl(messages, getParts)
  }

  /**
   * 从单个 turn 的助手消息集合提取 SQL
   *
   * @param assistantMessages - 助手消息列表
   * @param getParts - 根据消息 ID 获取分片
   * @returns 去重后的 SQL 列表
   */
  static extractSqlFromTurn(
    assistantMessages: Message[],
    getParts: (messageID: string) => Part[] | undefined,
  ): string[] {
    return extractSqlFromTurnImpl(assistantMessages, getParts)
  }
}

