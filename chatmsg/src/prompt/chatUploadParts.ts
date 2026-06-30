import mammoth from "mammoth"
import {
  CHAT_UPLOAD_ALLOWED_EXTENSIONS,
  CHAT_UPLOAD_MAX_FILE_BYTES,
  chatUploadAllowedTypesHint,
} from "./chatUploadConstants"

export { CHAT_UPLOAD_MAX_FILES } from "./chatUploadConstants"

const ALLOWED_EXT = new Set<string>(CHAT_UPLOAD_ALLOWED_EXTENSIONS)

const EXT_INVALID_MESSAGE = `仅支持 ${chatUploadAllowedTypesHint()}；旧版 Word 请另存为 .docx 后再上传`

const maxFileMb = Math.round(CHAT_UPLOAD_MAX_FILE_BYTES / (1024 * 1024))

export function assertAllowedUpload(name: string, size: number): void {
  if (size > CHAT_UPLOAD_MAX_FILE_BYTES) {
    throw new Error(`文件大小超过单文件上限（${maxFileMb}MB）`)
  }

  const lower = name.toLowerCase()
  const dot = lower.lastIndexOf(".")
  if (dot < 0) {
    throw new Error(EXT_INVALID_MESSAGE)
  }

  const ext = lower.slice(dot)
  if (!ALLOWED_EXT.has(ext)) {
    throw new Error(EXT_INVALID_MESSAGE)
  }
}

export async function extractDocxWithMammoth(file: File): Promise<string> {
  const ab = await file.arrayBuffer()
  const { value } = await mammoth.extractRawText({ arrayBuffer: ab })
  return value ?? ""
}

/** UTF-8 → `data:text/plain;base64,...`（标准 base64，非 url-safe） */
export function buildDataTextPlainUrl(utf8: string): string {
  const bytes = new TextEncoder().encode(utf8)
  const step = 8192
  const chunks: string[] = []
  for (let i = 0; i < bytes.length; i += step) {
    const end = Math.min(i + step, bytes.length)
    let s = ""
    for (let j = i; j < end; j++) s += String.fromCharCode(bytes[j]!)
    chunks.push(s)
  }
  return `data:text/plain;base64,${btoa(chunks.join(""))}`
}

export type PromptPartBody =
  | { type: "text"; text: string }
  | { type: "file"; mime: string; filename: string; url: string }
  | {
      type: "file"
      mime: string
      filename: string
      /** 工作区行内文件引用：source.text 区间覆盖 text part 里 `@绝对路径` 全串 */
      source: {
        type: "file"
        path: string
        text: { value: string; start: number; end: number }
      }
    }

/**
 * 为工作区文件 chip 生成带 source.text 区间的 file part。
 * 区间是相对于 text part 的纯文本（materialize 后 `@绝对路径` 在文本里的字符位置），
 * 渲染端 HighlightedTextView 用该区间把整段（含空格）高亮为 file chip。
 */
export function buildWorkspaceFileRefParts(
  chips: { path: string; name: string; type: "dir" | "file" }[],
  text: string,
): PromptPartBody[] {
  const parts: PromptPartBody[] = []
  let searchFrom = 0
  for (const chip of chips) {
    const mention = chip.type === "dir" ? `@${chip.path}/` : `@${chip.path}`
    const start = text.indexOf(mention, searchFrom)
    if (start < 0) continue
    const end = start + mention.length
    parts.push({
      type: "file",
      mime: chip.type === "dir" ? "text/directory" : "text/plain",
      filename: chip.name,
      source: {
        type: "file",
        path: chip.path,
        text: { value: mention, start, end },
      },
    })
    searchFrom = end
  }
  return parts
}

export async function buildPromptPartsForUpload(
  files: File[],
  userText: string,
  extractDocx: (file: File) => Promise<string>,
): Promise<PromptPartBody[]> {
  const parts: PromptPartBody[] = []
  const textFiles: File[] = []
  const docxFiles: File[] = []
  for (const f of files) {
    const n = f.name.toLowerCase()
    if (n.endsWith(".txt") || n.endsWith(".md")) textFiles.push(f)
    else if (n.endsWith(".docx")) docxFiles.push(f)
  }
  for (const f of textFiles) {
    const text = await f.text()
    parts.push({
      type: "file",
      mime: "text/plain",
      filename: f.name,
      url: buildDataTextPlainUrl(text),
    })
  }
  for (const f of docxFiles) {
    const body = await extractDocx(f)
    parts.push({
      type: "text",
      text: `【附件：${f.name}】\n\n${body}`,
    })
  }
  parts.push({ type: "text", text: userText })
  return parts
}
