<script setup lang="ts">
defineProps<{
  worktree: string
  onWorktreeChange: (value: string) => void
}>()
</script>

<template>
  <div
    class="size-full flex flex-col justify-center items-center gap-4 flex-[1_0_0] self-stretch max-w-[1100px] 3xl:max-w-[1400px] 4xl:max-w-[1700px] 5xl:max-w-[1900px] mx-auto px-6 pb-[calc(var(--prompt-height,11.25rem)+64px)]"
  />
</template>
