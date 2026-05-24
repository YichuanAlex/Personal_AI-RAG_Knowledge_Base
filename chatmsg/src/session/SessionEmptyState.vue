<script setup lang="ts">
import { Mark } from "../widget/logo/Mark"

defineProps<{
  message: string
  class?: string
}>()
</script>

<template>
  <div :class="[$props.class ?? 'h-full px-4 pb-30 flex flex-col items-center justify-center text-center gap-6']">
    <Mark.View class="w-14 opacity-10" />
    <div class="text-14-regular text-text-weak max-w-56">{{ message }}</div>
  </div>
</template>
