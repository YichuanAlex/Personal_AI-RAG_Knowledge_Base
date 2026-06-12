import type { FilePart, Part as PartType, TextPart } from "../shared/sdk/client"
import type { SessionDataStore } from "../session/SessionDataContext"
import { PartUtils } from "./PartUtils"
const DEFAULT_MAX_LEN = 120

function truncate(text: string, maxLen: number): string {
  const normalized = text.replace(/\s+/g, " ").trim()
  if (normalized.length <= maxLen) return normalized
  return `${normalized.slice(0, maxLen - 1)}…`
}

/** 从用户 turn 的 part 中提取时间轴悬浮预览文案 */
export function extractUserTurnPreview(
  messageID: string,
  store: SessionDataStore,
  options?: { maxLength?: number; emptyLabel?: string },
): string {
  const maxLen = options?.maxLength ?? DEFAULT_MAX_LEN
  const emptyLabel = options?.emptyLabel ?? ""
  const parts = store.part[messageID] ?? []

  for (const part of parts) {
    const preview = previewFromPart(part)
    if (preview) return truncate(preview, maxLen)
  }

  for (const part of parts) {
    if (!PartUtils.isAttachment(part)) continue
    const file = part as FilePart
    const name = file.filename?.trim() || file.url?.trim()
    if (name) return truncate(`附件：${name}`, maxLen)
  }

  return emptyLabel
}

function previewFromPart(part: PartType | undefined): string | undefined {
  if (!part) return undefined
  if (part.type !== "text") return undefined

  const textPart = part as TextPart & { synthetic?: boolean; ignored?: boolean }
  if (textPart.synthetic || textPart.ignored) return undefined
  const text = (textPart.text ?? "").trim()
  if (!text) return undefined
  return text
}
