<template>
  <div class="question-datetime">
    <w-date-picker
      v-model="selectedDatetimeObj"
      mode="datetime"
      :disabled-date="disabledDate"
      placeholder="请选择日期时间"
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

const selectedDatetimeObj = ref<Date | undefined>(undefined)

// 从父组件传入的已回答值恢复显示
watch(() => props.value, (newValue) => {
  if (newValue && !selectedDatetimeObj.value) {
    selectedDatetimeObj.value = new Date(newValue)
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

function formatDatetime(date: Date): string {
  const y = date.getFullYear()
  const m = String(date.getMonth() + 1).padStart(2, "0")
  const d = String(date.getDate()).padStart(2, "0")
  const h = String(date.getHours()).padStart(2, "0")
  const mi = String(date.getMinutes()).padStart(2, "0")
  return `${y}-${m}-${d}T${h}:${mi}`
}

function handleChange(value: Date | string | undefined) {
  if (!value) return
  let formatted: string
  if (value instanceof Date) {
    formatted = formatDatetime(value)
  } else if (typeof value === "string") {
    formatted = value
  } else {
    return
  }
  emit("answer", [formatted])
}
</script>

<style scoped>
.question-datetime {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
</style>