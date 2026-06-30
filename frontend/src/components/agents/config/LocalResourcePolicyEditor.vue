<script setup lang="ts">
import type { ResourcePolicyBlock } from '@/utils/localAgentConfigAdapter'
import { listToMultiline, multilineToList } from '@/utils/localAgentConfigAdapter'

const props = defineProps<{
  modelValue: ResourcePolicyBlock
  readonly?: boolean
}>()

const emit = defineEmits<{
  'update:modelValue': [ResourcePolicyBlock]
}>()

function updateField(field: keyof ResourcePolicyBlock, raw: string) {
  emit('update:modelValue', {
    ...props.modelValue,
    [field]: multilineToList(raw),
  })
}
</script>

<template>
  <div class="policy-grid">
    <div class="policy-block">
      <div class="policy-title">Allow</div>
      <ElInput
        :model-value="listToMultiline(modelValue.allow)"
        type="textarea"
        :rows="4"
        placeholder="每行一项，支持 *"
        :readonly="readonly"
        @update:model-value="updateField('allow', $event)"
      />
    </div>
    <div class="policy-block">
      <div class="policy-title">Deny</div>
      <ElInput
        :model-value="listToMultiline(modelValue.deny)"
        type="textarea"
        :rows="4"
        placeholder="每行一项"
        :readonly="readonly"
        @update:model-value="updateField('deny', $event)"
      />
    </div>
    <div class="policy-block">
      <div class="policy-title">Ask</div>
      <ElInput
        :model-value="listToMultiline(modelValue.ask)"
        type="textarea"
        :rows="4"
        placeholder="每行一项"
        :readonly="readonly"
        @update:model-value="updateField('ask', $event)"
      />
    </div>
  </div>
</template>

<style scoped>
.policy-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
}

.policy-title {
  margin-bottom: 6px;
  font-size: 12px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}

@media (max-width: 900px) {
  .policy-grid {
    grid-template-columns: 1fr;
  }
}
</style>
