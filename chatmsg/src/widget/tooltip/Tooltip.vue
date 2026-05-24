<script setup lang="ts">
defineProps<{ value?: unknown; placement?: string }>()
</script>

<template>
  <span class="inline-flex"><slot /></span>
</template>
