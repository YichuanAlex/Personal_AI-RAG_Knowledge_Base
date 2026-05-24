<template>
  <div class="question-number">
    <div class="question-number__input-row">
      <w-input-number
        v-model="currentValue"
        :min="min"
        :max="max"
        :step="step"
        placeholder="请输入数值"
        @change="handleChange"
      />
      <span v-if="unit" class="question-number__unit">{{ unit }}</span>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, watch } from "vue"

const props = withDefaults(
  defineProps<{
    min?: number
    max?: number
    step?: number
    unit?: string
    value?: string
  }>(),
  { step: 1 },
)

const emit = defineEmits<{
  answer: [value: string[]]
}>()

const currentValue = ref<number | undefined>(undefined)

// 从父组件传入的已回答值恢复显示
watch(() => props.value, (newValue) => {
  if (newValue && currentValue.value === undefined) {
    currentValue.value = Number(newValue)
  }
}, { immediate: true })

function handleChange(value: number | undefined) {
  if (value === undefined || value === null) return
  emit("answer", [String(value)])
}
</script>

<style scoped>
.question-number {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.question-number__input-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.question-number__unit {
  font-size: 14px;
  color: #000;
  font-weight: 500;
}
</style>