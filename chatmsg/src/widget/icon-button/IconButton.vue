<script setup lang="ts">
defineProps<{
  icon?: string
  variant?: string
  class?: string
  tabIndex?: number
  "aria-label"?: string
}>()
const emit = defineEmits<{ click: [e: MouseEvent] }>()
</script>

<template>
  <button
    type="button"
    :class="['inline-flex items-center justify-center rounded p-1 border border-neutral-300', $props.class]"
    :tabindex="$props.tabIndex"
    :aria-label="$props['aria-label']"
    @click="emit('click', $event)"
  >
    <span class="text-xs">{{ icon }}</span>
  </button>
</template>
