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
