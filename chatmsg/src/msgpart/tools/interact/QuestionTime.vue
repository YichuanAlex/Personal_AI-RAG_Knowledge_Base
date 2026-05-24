<template>
  <div class="question-time">
    <w-time-picker
      v-model="selectedTimeObj"
      :min-time="minTime"
      :max-time="maxTime"
      placeholder="请选择时间"
      @change="handleChange"
    />
  </div>
</template>

<script setup lang="ts">
import { ref, watch } from "vue"

const props = defineProps<{
  minTime?: string
  maxTime?: string
  value?: string
}>()

const emit = defineEmits<{
  answer: [value: string[]]
}>()

const selectedTimeObj = ref<Date | undefined>(undefined)

// 从父组件传入的已回答值恢复显示
// time value 格式为 "HH:mm"，构造一个 Date 对象来回显
watch(() => props.value, (newValue) => {
  if (newValue && !selectedTimeObj.value) {
    const [h, m] = newValue.split(":").map(Number)
    const d = new Date()
    d.setHours(h, m, 0, 0)
    selectedTimeObj.value = d
  }
}, { immediate: true })

function handleChange(value: Date | string | undefined) {
  if (!value) return
  let formatted: string
  if (value instanceof Date) {
    const h = String(value.getHours()).padStart(2, "0")
    const m = String(value.getMinutes()).padStart(2, "0")
    formatted = `${h}:${m}`
  } else if (typeof value === "string") {
    formatted = value.substring(0, 5)
  } else {
    return
  }
  emit("answer", [formatted])
}
</script>

<style scoped>
.question-time {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
</style>