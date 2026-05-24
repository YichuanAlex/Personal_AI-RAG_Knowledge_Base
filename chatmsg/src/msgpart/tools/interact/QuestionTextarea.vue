<template>
  <div class="question-textarea">
    <w-input
      type="textarea"
      v-model="currentValue"
      :placeholder="placeholder"
      :maxlength="maxLength"
      :show-word-limit="Boolean(maxLength)"
      @change="handleChange"
    />
  </div>
</template>

<script setup lang="ts">
import { ref, watch } from "vue"

const props = withDefaults(
  defineProps<{
    placeholder?: string
    maxLength?: number
    value?: string
  }>(),
  { placeholder: "请输入" },
)

const emit = defineEmits<{
  answer: [value: string[]]
}>()

const currentValue = ref("")

// 从父组件传入的已回答值恢复显示
watch(() => props.value, (newValue) => {
  if (newValue && !currentValue.value) {
    currentValue.value = newValue
  }
}, { immediate: true })

function handleChange(value: string) {
  const trimmed = (value ?? "").trim()
  if (trimmed) {
    emit("answer", [trimmed])
  }
}
</script>

<style scoped>
.question-textarea {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
</style>