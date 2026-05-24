<template>
  <div class="question-options">
    <button
      v-for="(opt, oi) in options"
      :key="oi"
      :class="['question-option', { 'is-picked': isOptionPicked(opt.label) }]"
      @click="emit('select', oi)"
    >
      <span :class="['question-option__check', { 'is-checked': isOptionPicked(opt.label) }]" />
      <span class="question-option__body">
        <span class="question-option__label">{{ opt.label }}</span>
        <span v-if="opt.description" class="question-option__desc">{{ opt.description }}</span>
      </span>
    </button>

    <!-- 自定义输入选项 -->
    <button
      :class="['question-option', { 'is-picked': isCustomPicked }]"
      @click="emit('startCustom')"
    >
      <span :class="['question-option__check', { 'is-checked': isCustomPicked }]" />
      <span class="question-option__body">
        <span class="question-option__label">输入自己的答案</span>
      </span>
    </button>

    <!-- 自定义输入表单 -->
    <form v-if="isEditing" class="question-custom" @submit.prevent="handleCustomSubmit">
      <input
        ref="customInputRef"
        :value="customInput"
        type="text"
        placeholder="请输入你的答案"
        class="question-custom__input"
        @input="emit('updateCustomInput', ($event.target as HTMLInputElement).value)"
      />
      <button type="submit" class="w3-btn w3-btn--primary w3-btn--small">
        {{ multiple ? '添加' : '提交' }}
      </button>
      <button type="button" class="w3-btn w3-btn--default w3-btn--small" @click="emit('cancelCustom')">
        取消
      </button>
    </form>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, nextTick, watch } from "vue"

interface QuestionOptionItem {
  label: string
  description: string
}

const props = defineProps<{
  options: QuestionOptionItem[]
  pickedLabels: string[]
  multiple: boolean
  isEditing: boolean
  customInput: string
}>()

const emit = defineEmits<{
  select: [optIndex: number]
  startCustom: []
  submitCustom: [value: string]
  cancelCustom: []
  updateCustomInput: [value: string]
}>()

const customInputRef = ref<HTMLInputElement | null>(null)

function isOptionPicked(label: string): boolean {
  return props.pickedLabels.includes(label)
}

const isCustomPicked = computed(() => {
  const value = props.customInput.trim()
  if (!value) return false
  return props.pickedLabels.includes(value)
})

function handleCustomSubmit() {
  const value = props.customInput.trim()
  if (!value) return
  emit("submitCustom", value)
}

watch(() => props.isEditing, (val) => {
  if (val) nextTick(() => customInputRef.value?.focus())
})
</script>

<style scoped>
.question-options {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.question-option {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  width: 100%;
  padding: 10px 12px;
  font-size: 14px;
  text-align: left;
  background: #fff;
  border: 1px solid #c9c9c9;
  border-radius: 4px;
  cursor: pointer;
  outline: none;
  transition: border-color 0.2s, background-color 0.2s;
}

.question-option:hover {
  border-color: #2d5afa;
}

.question-option.is-picked {
  border-color: #2d5afa;
  background: rgba(45, 90, 250, 0.04);
}

.question-option__check {
  display: inline-block;
  flex-shrink: 0;
  width: 14px;
  height: 14px;
  margin-top: 1px;
  border: 2px solid #c9c9c9;
  border-radius: 2px;
  background: #fff;
  position: relative;
  transition: border-color 0.2s, background-color 0.2s;
}

.question-option:hover .question-option__check {
  border-color: #2d5afa;
}

.question-option__check.is-checked {
  border-color: #2d5afa;
  background: #2d5afa;
}

.question-option__check.is-checked::after {
  content: "";
  position: absolute;
  left: 2px;
  top: -1px;
  width: 4px;
  height: 7px;
  border: 2px solid #fff;
  border-left: 0;
  border-top: 0;
  transform: rotate(45deg);
}

.question-option__body {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.question-option__label {
  font-size: 14px;
  font-weight: 500;
  color: #000;
  line-height: 1.4;
}

.question-option.is-picked .question-option__label {
  color: #2d5afa;
}

.question-option__desc {
  font-size: 12px;
  color: #999;
  line-height: 1.4;
}

.question-custom {
  display: flex;
  gap: 8px;
  align-items: center;
  padding-left: 22px;
}

.question-custom__input {
  flex: 1;
  height: 32px;
  padding: 0 8px;
  font-size: 14px;
  color: #000;
  background: #fff;
  border: 1px solid #c9c9c9;
  border-radius: 4px;
  outline: none;
  transition: border-color 0.2s, box-shadow 0.2s;
}

.question-custom__input::placeholder {
  color: #999;
}

.question-custom__input:hover {
  border-color: #2d5afa;
}

.question-custom__input:focus {
  border-color: #2d5afa;
  box-shadow: 0 0 0 2px rgba(45, 90, 250, 0.2);
}

.w3-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  line-height: 1;
  white-space: nowrap;
  cursor: pointer;
  font-weight: 500;
  border-radius: 4px;
  outline: none;
  transition: color 0.1s, border-color 0.1s, background-color 0.1s;
  border: 1px solid #c9c9c9;
  background: #fff;
  color: #000;
}

.w3-btn--small {
  height: 28px;
  padding: 7px 12px;
  font-size: 12px;
}

.w3-btn--primary {
  color: #fff;
  background: #2d5afa;
  border-color: #2d5afa;
}

.w3-btn--primary:hover {
  background: #5175f4;
  border-color: #5175f4;
}

.w3-btn--primary:active {
  background: #1d39c4;
  border-color: #1d39c4;
}

.w3-btn--default:hover {
  color: #2d5afa;
  border-color: #2d5afa;
  background: #eaeefe;
}

.w3-btn--default:active {
  color: #2d5afa;
  border-color: #2d5afa;
  background: #eaeefe;
}

.w3-btn:focus-visible {
  outline: 2px solid rgba(45, 90, 250, 0.2);
  outline-offset: 1px;
}

.w3-btn:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}
</style>