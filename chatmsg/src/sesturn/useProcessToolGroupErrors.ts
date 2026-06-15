import { computed, type ComputedRef } from "vue"
import { injectProcessPartErrors } from "./injectProcessPartErrors"

type PartRef = { part: { id: string; tool?: string } }

const PROCESS_SUPPRESSED_SURFACE_TOOLS = new Set([
  "display_surface",
  "await_surface",
  "question",
])

function partHasExpandableProcessContent(
  part: PartRef["part"],
  partErrors: Record<string, string>,
): boolean {
  const err = partErrors[part.id]
  if (!err) return true
  const tool = typeof part.tool === "string" ? part.tool : ""
  if (PROCESS_SUPPRESSED_SURFACE_TOOLS.has(tool)) return false
  return true
}

export function useProcessToolGroupErrors(parts: PartRef[]): {
  hasError: ComputedRef<boolean>
  errorTooltip: ComputedRef<string | undefined>
  hasExpandableContent: ComputedRef<boolean>
} {
  const ctx = injectProcessPartErrors()
  const groupErrors = computed(() => {
    if (!ctx) return [] as string[]
    const errs: string[] = []
    for (const x of parts) {
      const msg = ctx.partErrors.value[x.part.id]
      if (msg) errs.push(msg)
    }
    return errs
  })
  const hasError = computed(() => groupErrors.value.length > 0)
  const errorTooltip = computed(() => {
    if (!groupErrors.value.length) return undefined
    return groupErrors.value.join("\n\n")
  })
  const hasExpandableContent = computed(() => {
    if (!ctx) return parts.length > 0
    const partErrors = ctx.partErrors.value
    return parts.some((x) => partHasExpandableProcessContent(x.part, partErrors))
  })
  return { hasError, errorTooltip, hasExpandableContent }
}
