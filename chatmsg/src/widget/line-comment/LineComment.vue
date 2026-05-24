<script setup lang="ts">
defineProps<{
  id: string
  top?: number
  open?: boolean
  comment: string
  selection: string
}>()
defineEmits<{ mouseEnter: []; click: [] }>()
</script>

<template>
  <div class="absolute text-xs border rounded p-1 bg-white" :style="top != null ? { top: `${top}px` } : {}">
    {{ comment }}
  </div>
</template>
