<script setup lang="ts">
const props = defineProps<{
  modelValue: string[]
  readonly?: boolean
  placeholder?: string
}>()

const emit = defineEmits<{
  'update:modelValue': [string[]]
}>()

function addItem() {
  emit('update:modelValue', [...props.modelValue, ''])
}

function updateItem(index: number, value: string) {
  const next = [...props.modelValue]
  next[index] = value
  emit('update:modelValue', next)
}

function removeItem(index: number) {
  const next = [...props.modelValue]
  next.splice(index, 1)
  emit('update:modelValue', next)
}
</script>

<template>
  <div class="list-field">
    <div v-for="(item, index) in modelValue" :key="index" class="list-row">
      <ElInput
        :model-value="item"
        :placeholder="placeholder"
        :readonly="readonly"
        @update:model-value="updateItem(index, $event)"
      />
      <ElButton v-if="!readonly" text type="danger" @click="removeItem(index)">删除</ElButton>
    </div>
    <ElButton v-if="!readonly" plain @click="addItem">添加一项</ElButton>
  </div>
</template>

<style scoped>
.list-field {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.list-row {
  display: flex;
  gap: 8px;
  align-items: center;
}
</style>
