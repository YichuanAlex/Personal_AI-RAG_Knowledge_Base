type ErrorTranslator = (key: string, params?: Record<string, string | number>) => string

/** 过程视口内联错误摘要（完整原文走 ProcessToolErrorTip） */
export function resolveProcessErrorSummary(
  detail: string,
  toolName: string,
  t: ErrorTranslator,
): string {
  const lower = detail.toLowerCase()
  if (lower.includes("failed to read file") || lower.includes("read file")) {
    return t("ui.error.readFileFailed")
  }
  if (lower.includes("failed to write") || lower.includes("write file")) {
    return t("ui.error.writeFileFailed")
  }
  if (toolName === "read") return t("ui.error.readFileFailed")
  if (toolName === "write" || toolName === "edit" || toolName === "multiedit") {
    return t("ui.error.writeFileFailed")
  }
  return t("ui.error.operationFailed")
}
