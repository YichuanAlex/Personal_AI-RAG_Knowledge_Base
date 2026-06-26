type ErrorTranslator = (key: string, params?: Record<string, string | number>) => string

type FileToolErrorKind = "read" | "write"

const READ_FILE_ERROR_RE = /^(?:failed to )?read file:\s*(.+)$/i
const WRITE_FILE_ERROR_RE = /^(?:failed to )?write(?:\s+file)?:\s*(.+)$/i

function parseFileToolError(detail: string): { kind: FileToolErrorKind; path: string } | null {
  const trimmed = detail.trim()
  if (!trimmed) return null

  const readMatch = trimmed.match(READ_FILE_ERROR_RE)
  if (readMatch?.[1]) return { kind: "read", path: readMatch[1].trim() }

  const writeMatch = trimmed.match(WRITE_FILE_ERROR_RE)
  if (writeMatch?.[1]) return { kind: "write", path: writeMatch[1].trim() }

  const openQuoted =
    trimmed.match(/open\s+'([^']+)'/i) ?? trimmed.match(/open\s+"([^"]+)"/i)
  if (openQuoted?.[1]) return { kind: "read", path: openQuoted[1].trim() }

  return null
}

export function formatProcessFileErrorLabel(kind: FileToolErrorKind, path: string): string {
  return kind === "read" ? `read file: ${path}` : `write file: ${path}`
}

/** 从工具错误原文中提取文件路径 */
export function extractPathFromToolError(detail: string): string | null {
  return parseFileToolError(detail)?.path ?? null
}

function fileToolKind(toolName: string, detail: string): FileToolErrorKind | null {
  const lower = detail.toLowerCase()
  if (toolName === "read" || lower.includes("read file") || lower.includes("failed to read")) {
    return "read"
  }
  if (
    toolName === "write" ||
    toolName === "write_begin" ||
    toolName === "write_content" ||
    toolName === "edit" ||
    toolName === "multiedit" ||
    lower.includes("write file") ||
    lower.includes("failed to write")
  ) {
    return "write"
  }
  return null
}

/** 过程视口内联错误标题：如 read file: F:\\path，完整原文走 ProcessToolErrorTip */
export function resolveProcessErrorSummary(
  detail: string,
  toolName: string,
  t: ErrorTranslator,
  inputPath?: string,
): string {
  const parsed = parseFileToolError(detail)
  if (parsed) return formatProcessFileErrorLabel(parsed.kind, parsed.path)

  const normalizedInput = inputPath?.trim()
  if (normalizedInput) {
    const kind = fileToolKind(toolName, detail)
    if (kind) return formatProcessFileErrorLabel(kind, normalizedInput)
  }

  const lower = detail.toLowerCase()
  if (lower.includes("failed to read file") || lower.includes("read file")) {
    return t("ui.error.readFileFailed")
  }
  if (lower.includes("failed to write") || lower.includes("write file")) {
    return t("ui.error.writeFileFailed")
  }
  if (toolName === "read") return t("ui.error.readFileFailed")
  if (
    toolName === "write" ||
    toolName === "write_begin" ||
    toolName === "write_content" ||
    toolName === "edit" ||
    toolName === "multiedit"
  ) {
    return t("ui.error.writeFileFailed")
  }
  return t("ui.error.operationFailed")
}
