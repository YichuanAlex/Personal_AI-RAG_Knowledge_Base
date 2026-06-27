<template>
  <span v-if="additions > 0 || deletions > 0" data-component="pierre-diff-changes" class="font-mono text-[11px] tabular-nums">
    <span class="text-emerald-600">+{{ additions }}</span>
    <span class="ml-1 text-red-500">-{{ deletions }}</span>
  </span>
</template>

<script setup lang="ts">
import { computed } from "vue"
import { diffLines } from "diff"

interface ChangesLike {
  file?: string
  before?: string
  after?: string
  additions?: number
  deletions?: number
}

const props = defineProps<{ changes: ChangesLike }>()

const additions = computed(() => {
  if (typeof props.changes.additions === "number") return props.changes.additions
  return countChanges(props.changes, "added")
})

const deletions = computed(() => {
  if (typeof props.changes.deletions === "number") return props.changes.deletions
  return countChanges(props.changes, "removed")
})

function countChanges(c: ChangesLike, side: "added" | "removed"): number {
  const before = c.before ?? ""
  const after = c.after ?? ""
  if (before === after) return 0
  try {
    const parts = diffLines(before, after)
    return parts.reduce((sum, part) => {
      if (part[side]) {
        const lines = part.value.split("\n")
        // 末尾换行产生的空串不计入
        return sum + Math.max(0, lines.length - (lines[lines.length - 1] === "" ? 1 : 0))
      }
      return sum
    }, 0)
  } catch {
    return 0
  }
}
</script>
