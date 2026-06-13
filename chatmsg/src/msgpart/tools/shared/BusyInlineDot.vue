<template>
  <span
    data-component="inline-busy-dot"
    :data-variant="variant === 'thinking' ? 'thinking' : undefined"
    aria-hidden="true"
  />
</template>

<script setup lang="ts">
export type BusyInlineDotVariant = "mcp" | "thinking"

withDefaults(
  defineProps<{
    /** mcp：与工具组 busy 点一致；thinking：略小脉冲、用于思考行 */
    variant?: BusyInlineDotVariant
  }>(),
  { variant: "mcp" },
)
</script>
