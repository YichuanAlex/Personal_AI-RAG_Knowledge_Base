<script setup lang="ts">
defineProps<{ top?: number; value: string; selection: string }>()
defineEmits<{ cancel: []; submit: [string]; input: [string] }>()
</script>

<template>
  <div class="absolute z-10 border rounded bg-white p-2" :style="top != null ? { top: `${top}px` } : {}">
    <textarea :value="value" class="w-full text-xs" @input="$emit('input', ($event.target as HTMLTextAreaElement).value)" />
    <div class="flex gap-1 mt-1">
      <button type="button" class="text-xs" @click="$emit('cancel')">取消</button>
      <button type="button" class="text-xs" @click="$emit('submit', value)">确定</button>
    </div>
  </div>
</template>
