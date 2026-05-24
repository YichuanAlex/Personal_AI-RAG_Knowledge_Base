<template>
  <div class="question-select">
    <!-- 选项少时使用 radio-group -->
    <w-radio-group v-if="options.length <= 5" v-model="selectedLabel" @change="handleRadioChange">
      <w-radio v-for="opt in options" :key="opt.label" :value="opt.label">
        {{ opt.label }}
        <span v-if="opt.description" class="question-select__desc">（{{ opt.description }}）</span>
      </w-radio>
    </w-radio-group>

    <!-- 选项多时使用 select -->
    <w-select v-else v-model="selectedLabel" placeholder="请选择" @change="handleSelectChange">
      <w-option v-for="opt in options" :key="opt.label" :label="opt.label" :value="opt.label" />
    </w-select>

    <!-- 自定义输入 -->
    <div v-if="custom && isCustomMode" class="question-select__custom">
      <w-input v-model="customValue" placeholder="请输入你的答案" style="flex: 1" />
      <w-button type="primary" size="small" @click="submitCustom">提交</w-button>
    </div>

    <!-- 自定义输入入口按钮 -->
    <w-button v-if="custom && !isCustomMode && !selectedLabel" type="text" size="small" @click="isCustomMode = true">
      输入自己的答案
    </w-button>
  </div>
</template>

<script setup lang="ts">
import { ref, watch } from "vue"

interface QuestionOptionItem {
  label: string
  description: string
}

const props = withDefaults(
  defineProps<{
    options: QuestionOptionItem[]
    custom?: boolean
    value?: string
  }>(),
  { custom: true },
)

const emit = defineEmits<{
  answer: [value: string[]]
}>()

const selectedLabel = ref<string>("")
const isCustomMode = ref(false)
const customValue = ref("")

// 从父组件传入的已回答值恢复显示
watch(() => props.value, (newValue) => {
  if (newValue && !selectedLabel.value) {
    selectedLabel.value = newValue
  }
}, { immediate: true })

function handleRadioChange(value: string) {
  emit("answer", [value])
}

function handleSelectChange(value: string) {
  emit("answer", [value])
}

function submitCustom() {
  const value = customValue.value.trim()
  if (!value) return
  emit("answer", [value])
}
</script>

<style scoped>
.question-select {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.question-select__desc {
  color: #999;
  font-size: 12px;
}

.question-select__custom {
  display: flex;
  gap: 8px;
  align-items: center;
}
</style>