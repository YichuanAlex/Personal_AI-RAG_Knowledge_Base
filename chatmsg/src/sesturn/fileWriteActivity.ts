import type { ToolPart } from "../shared/sdk"

export type FileWriteDisplayMode = "waiting" | "streaming" | "flyfish"

export interface FileWriteActivityModel {
  tool: string
  filePath: string
  fileName: string
  content: string
  mode: FileWriteDisplayMode
  status: string
}

const PREVIEWABLE_EXT = [".md", ".markdown", ".pdf"]

export const FILE_WRITE_ACTIVITY_TOOLS = new Set([
  "write",
  "write_begin",
  "write_content",
  "edit",
  "multiedit",
])

const STREAM_WRITE_TOOLS = new Set(["write", "write_content"])

const CONTENT_STEP_TOOLS = new Set(["write", "write_content"])

export function isPreviewableFilePath(filePath: string): boolean {
  const lower = filePath.trim().toLowerCase()
  return PREVIEWABLE_EXT.some((ext) => lower.endsWith(ext))
}

export type WriteStreamFields = {
  filePath: string
  content: string
}

/** 从 input + 增量 raw 合并解析 path/content（completed 后 input 可能被裁剪时 raw 仍保留全文） */
export function resolveWriteStreamFields(state: {
  input?: Record<string, unknown>
  raw?: string
  metadata?: { filediff?: { file?: string; after?: string } }
} | undefined, tool: string): WriteStreamFields {
  if (!state) return { filePath: "", content: "" }
  const input = state.input ?? {}
  const raw = typeof state.raw === "string" ? state.raw : ""
  const metadata = state.metadata

  if (STREAM_WRITE_TOOLS.has(tool)) {
    return {
      filePath: pickString(
        input.filePath,
        input.path,
        extractPartialJsonStringField(raw, "filePath"),
        extractPartialJsonStringField(raw, "path"),
      ),
      content: pickString(input.content, extractPartialJsonStringField(raw, "content")),
    }
  }

  const filediff = metadata?.filediff
  return {
    filePath: pickString(
      filediff?.file,
      input.filePath,
      input.path,
      extractPartialJsonStringField(raw, "filePath"),
      extractPartialJsonStringField(raw, "path"),
    ),
    content: pickString(filediff?.after, input.newString, extractPartialJsonStringField(raw, "newString")),
  }
}

/** 时间线写文件活动区：write_content / write / edit / multiedit 且目标为 md/pdf（write_begin 走专用 chip） */
export function isFileWriteActivityTool(part: { type?: string; tool?: string; state?: unknown }): boolean {
  if (part.type !== "tool") return false
  const tool = part.tool
  if (tool === "write_begin") return false
  if (!tool || !FILE_WRITE_ACTIVITY_TOOLS.has(tool)) return false
  const model = resolveFileWriteActivity(part as ToolPart)
  return model !== null
}

/**
 * 严格映射后端 part 状态：
 * - pending + raw/input 可解析出递增 content → streaming
 * - running + input 有 content → streaming（按后端真实 content 展示，不做伪造）
 * - pending/running 尚无内容 → waiting（shimmer）
 * - completed + 有内容 → flyfish
 */
export function resolveFileWriteActivity(part: ToolPart): FileWriteActivityModel | null {
  const tool = part.tool
  if (!tool || tool === "write_begin" || !FILE_WRITE_ACTIVITY_TOOLS.has(tool)) return null

  const state = part.state as {
    status?: string
    input?: Record<string, unknown>
    raw?: string
    metadata?: { filediff?: { file?: string; after?: string } }
    output?: string
  } | undefined
  if (!state) return null

  const status = state.status ?? "pending"
  if (status === "error") return null

  let filePath = ""
  let content = ""

  if (CONTENT_STEP_TOOLS.has(tool)) {
    const fields = resolveWriteStreamFields(state, tool)
    filePath = fields.filePath
    content = fields.content
  } else {
    const fields = resolveWriteStreamFields(state, tool)
    filePath = fields.filePath
    content = fields.content
  }

  if (filePath && !isPreviewableFilePath(filePath)) return null

  const fileName = filePath ? (filePath.split(/[/\\]/).pop() ?? filePath) : ""

  if (status === "completed") {
    if (!content.trim()) return null
    return { tool, filePath, fileName, content, mode: "flyfish", status }
  }

  if (status === "running" || status === "pending") {
    const partial = content.trim()
    if (partial) {
      return { tool, filePath, fileName, content: partial, mode: "streaming", status }
    }
    return { tool, filePath, fileName, content: "", mode: "waiting", status }
  }

  return null
}

function pickString(...values: unknown[]): string {
  for (const v of values) {
    if (typeof v === "string" && v.trim()) return v
  }
  return ""
}

/** 从不完整 JSON raw 中提取字符串字段（对齐后端 pending 增量 args） */
export function extractPartialJsonStringField(raw: string, field: string): string {
  if (!raw || !field) return ""
  const key = `"${field}"`
  const idx = raw.indexOf(key)
  if (idx < 0) return ""
  let i = idx + key.length
  while (i < raw.length && (raw[i] === " " || raw[i] === ":" || raw[i] === "\n" || raw[i] === "\r")) i++
  if (raw[i] !== '"') return ""
  i++
  let result = ""
  while (i < raw.length) {
    const c = raw[i]
    if (c === "\\" && i + 1 < raw.length) {
      const next = raw[i + 1]
      if (next === "n") result += "\n"
      else if (next === "t") result += "\t"
      else if (next === "r") result += "\r"
      else if (next === '"') result += '"'
      else if (next === "\\") result += "\\"
      else if (next === "/") result += "/"
      else if (next === "u" && i + 5 < raw.length) {
        const hex = raw.slice(i + 2, i + 6)
        if (/^[0-9a-fA-F]{4}$/.test(hex)) {
          result += String.fromCharCode(parseInt(hex, 16))
          i += 6
          continue
        }
        result += next
      } else result += next
      i += 2
      continue
    }
    if (c === '"') break
    result += c
    i++
  }
  return result
}
