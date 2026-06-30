<script setup lang="ts">
defineProps<{
  modelValue: string
  sourceLabel: string
  readonly?: boolean
}>()

defineEmits<{
  'update:modelValue': [string]
}>()
</script>

<template>
  <div class="advanced-panel">
    <ElAlert
      type="info"
      :closable="false"
      show-icon
      title="直接编辑 Markdown 源码；切回「表单配置」或保存时会解析回各字段。"
    />
    <div class="source-label">{{ sourceLabel }}</div>
    <ElInput
      :model-value="modelValue"
      type="textarea"
      class="advanced-editor"
      :autosize="{ minRows: 16, maxRows: 32 }"
      :readonly="readonly"
      @update:model-value="$emit('update:modelValue', $event)"
    />
  </div>
</template>

<style scoped>
.advanced-panel {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.source-label {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.advanced-editor :deep(.el-textarea__inner) {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
  line-height: 1.6;
}
</style>
