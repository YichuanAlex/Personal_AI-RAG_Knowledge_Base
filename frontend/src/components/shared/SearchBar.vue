<script setup lang="ts">
import { Search } from 'lucide-vue-next'
import { C } from '@/theme/colors'

const props = withDefaults(defineProps<{
  modelValue: string
  placeholder?: string
}>(), {
  placeholder: '搜索...',
})

defineEmits<{
  'update:modelValue': [value: string]
}>()
</script>

<template>
  <div
    class="flex items-center gap-2 rounded-xl px-3 h-9"
    :style="{ backgroundColor: C.panel, border: `1px solid ${C.border}` }"
  >
    <Search :size="14" :color="C.textMute" />
    <input
      type="text"
      :placeholder="props.placeholder"
      :value="modelValue"
      class="flex-1 bg-transparent outline-none text-sm"
      :style="{ color: C.text }"
      @input="$emit('update:modelValue', ($event.target as HTMLInputElement).value)"
    />
  </div>
</template>

<style scoped>
input::placeholder {
  color: v-bind('C.textFaint');
}
</style>
