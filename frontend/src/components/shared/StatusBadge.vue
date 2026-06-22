<script setup lang="ts">
import { computed } from 'vue'
import { badgeStyle } from '@/theme/colors'

const props = defineProps<{
  label: string
}>()

const style = computed(() => badgeStyle(props.label))
</script>

<template>
  <span
    class="inline-flex items-center rounded-full px-2.5 py-1 text-[11px] font-medium"
    :style="{ backgroundColor: style.background, color: style.color }"
  >
    {{ label }}
  </span>
</template>

<style scoped></style>
