/** 人类可读字节（如 6.35KB），用于附件药丸与消息卡片 */
export function formatBytes(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes < 0) return "—"
  if (bytes < 1024) return `${Math.round(bytes)}B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(bytes < 10 * 1024 ? 2 : 1)}KB`
  return `${(bytes / (1024 * 1024)).toFixed(1)}MB`
}

/** 从 `data:*;base64,` 的 payload 估算原始字节数，避免 `atob` 整段解码 */
export function estimateBytesFromDataUrl(url: string): number | undefined {
  const i = url.indexOf("base64,")
  if (i < 0) return undefined
  const b64 = url.slice(i + 7).replace(/\s/g, "")
  if (!b64.length) return 0
  const pad = b64.endsWith("==") ? 2 : b64.endsWith("=") ? 1 : 0
  return Math.floor((b64.length * 3) / 4) - pad
}

/** 从文件名取扩展名大写展示（如 MD、DOCX） */
export function fileExtDisplayLabel(fileName: string): string | undefined {
  const m = fileName.match(/\.([^.\\/]+)$/)
  if (!m) return undefined
  return m[1].toUpperCase()
}
