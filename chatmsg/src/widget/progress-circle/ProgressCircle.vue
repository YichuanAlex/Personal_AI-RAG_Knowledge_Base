<script setup lang="ts">
defineProps<{
  size?: number
  strokeWidth?: number
  percentage?: number
}>()
</script>

<template>
  <svg :width="size ?? 16" :height="size ?? 16" viewBox="0 0 16 16" aria-hidden="true">
    <circle cx="8" cy="8" r="6" fill="none" stroke="currentColor" :stroke-width="strokeWidth ?? 2" opacity="0.25" />
    <circle
      cx="8"
      cy="8"
      r="6"
      fill="none"
      stroke="currentColor"
      :stroke-width="strokeWidth ?? 2"
      stroke-dasharray="37.7"
      :stroke-dashoffset="37.7 * (1 - (percentage ?? 0) / 100)"
      transform="rotate(-90 8 8)"
    />
  </svg>
</template>
