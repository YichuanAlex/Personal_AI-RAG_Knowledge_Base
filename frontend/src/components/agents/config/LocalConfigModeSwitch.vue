<script setup lang="ts">
defineProps<{
  mode: 'normal' | 'advanced'
  advancedLabel?: string
}>()

const emit = defineEmits<{
  'update:mode': ['normal' | 'advanced']
}>()
</script>

<template>
  <div class="mode-row">
    <ElRadioGroup
      :model-value="mode"
      size="small"
      @update:model-value="emit('update:mode', $event as 'normal' | 'advanced')"
    >
      <ElRadioButton label="normal">表单配置</ElRadioButton>
      <ElRadioButton label="advanced">高级文本</ElRadioButton>
    </ElRadioGroup>
    <span v-if="mode === 'advanced' && advancedLabel" class="mode-label">{{ advancedLabel }}</span>
  </div>
</template>

<style scoped>
.mode-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.mode-label {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
</style>
