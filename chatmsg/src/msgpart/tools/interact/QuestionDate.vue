<template>
  <div class="question-date">
    <w-date-picker
      v-model="selectedDateObj"
      :disabled-date="disabledDate"
      placeholder="请选择日期"
      @change="handleChange"
    />
  </div>
</template>

<script setup lang="ts">
import { ref, watch } from "vue"

const props = defineProps<{
  minDate?: string
  maxDate?: string
  value?: string
}>()

const emit = defineEmits<{
  answer: [value: string[]]
}>()

// v-model 使用 Date 对象（TDesign 默认格式）
const selectedDateObj = ref<Date | undefined>(undefined)

// 从父组件传入的已回答值恢复显示
watch(() => props.value, (newValue) => {
  if (newValue && !selectedDateObj.value) {
    selectedDateObj.value = new Date(newValue)
  }
}, { immediate: true })

function disabledDate(date: Date): boolean {
  if (props.minDate) {
    const min = new Date(props.minDate)
    if (date < min) return true
  }
  if (props.maxDate) {
    const max = new Date(props.maxDate)
    const dateStr = formatDate(date)
    const maxStr = props.maxDate.substring(0, 10)
    if (dateStr > maxStr) return true
  }
  return false
}

function formatDate(date: Date): string {
  const y = date.getFullYear()
  const m = String(date.getMonth() + 1).padStart(2, "0")
  const d = String(date.getDate()).padStart(2, "0")
  return `${y}-${m}-${d}`
}

function handleChange(value: Date | string | undefined) {
  if (!value) return
  let formatted: string
  if (value instanceof Date) {
    formatted = formatDate(value)
  } else if (typeof value === "string") {
    formatted = value.substring(0, 10)
  } else {
    return
  }
  emit("answer", [formatted])
}
</script>

<style scoped>
.question-date {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
</style>