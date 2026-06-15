/** 与后端 A2uiFormIdResolver.isPlaceholderFormId 对齐 */
export function isPlaceholderA2uiFormId(formId: string | undefined | null): boolean {
  if (!formId || !formId.trim()) return true
  const id = formId.trim().toLowerCase()
  return id === "a2ui" || id === "a2ui-form" || id === "unknown" || id === "null"
}

/** 与后端 A2uiFormIdResolver.pickToolFormId 对齐（无 catalog 规范化） */
export function pickA2uiToolFormId(formId?: string, surfaceId?: string): string | undefined {
  if (!isPlaceholderA2uiFormId(formId)) return formId!.trim()
  if (surfaceId && surfaceId.trim()) return surfaceId.trim()
  if (formId && formId.trim()) return formId.trim()
  return undefined
}

export type SurfaceFormIdIssueKind = "missing" | "placeholder"

export function getSurfaceFormIdIssue(formId: string | undefined): SurfaceFormIdIssueKind | null {
  if (!formId || !formId.trim()) return "missing"
  if (isPlaceholderA2uiFormId(formId)) return "placeholder"
  return null
}
