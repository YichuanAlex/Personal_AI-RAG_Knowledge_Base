<script setup lang="ts">
defineProps<{ class?: string }>()
</script>

<template>
  <div :class="['rounded-md bg-neutral-200 dark:bg-neutral-700', $props.class]" aria-hidden="true" />
</template>
