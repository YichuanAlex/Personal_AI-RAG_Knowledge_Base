<script setup lang="ts">
import { ref } from "vue"
import { Button } from "../widget/button/Button"

const props = defineProps<{
  initialText?: string
}>()

const emit = defineEmits<{
  close: []
  apply: [text: string]
}>()

const draft = ref(props.initialText ?? "")
</script>

<template>
  <div class="inject-prompt-dialog" @click.stop>
    <h3 class="inject-prompt-dialog__title">注入提示词</h3>
    <p class="inject-prompt-dialog__hint">以下内容将注入到每次对话请求的 system 字段，留空则取消注入。</p>
    <textarea
      v-model="draft"
      class="inject-prompt-dialog__textarea"
      rows="10"
      placeholder="例如：患者上下文、业务约束、输出格式要求…"
    />
    <div class="inject-prompt-dialog__actions">
      <Button.View variant="ghost" size="small" @click="emit('close')">取消</Button.View>
      <Button.View variant="primary" size="small" @click="emit('apply', draft)">确定</Button.View>
    </div>
  </div>
</template>

<style scoped>
.inject-prompt-dialog {
  background: var(--surface-raised-stronger, #fff);
  border-radius: 12px;
  padding: 20px;
  max-width: 560px;
  width: calc(100vw - 32px);
  box-shadow: 0 12px 40px rgba(15, 23, 42, 0.18);
}

.inject-prompt-dialog__title {
  margin: 0 0 8px;
  font-size: 16px;
  font-weight: 600;
  color: var(--text-strong, #0f172a);
}

.inject-prompt-dialog__hint {
  margin: 0 0 12px;
  font-size: 13px;
  line-height: 1.5;
  color: var(--text-weaker, #64748b);
}

.inject-prompt-dialog__textarea {
  display: block;
  width: 100%;
  min-height: 180px;
  resize: vertical;
  border: 1px solid var(--border-weak-base, #e5e5e5);
  border-radius: 8px;
  padding: 10px 12px;
  font-size: 14px;
  line-height: 1.5;
  color: var(--text-base, #0f172a);
  background: var(--surface-base, #fff);
  box-sizing: border-box;
}

.inject-prompt-dialog__textarea:focus {
  outline: none;
  border-color: var(--border-interactive-base, #7c9cf5);
}

.inject-prompt-dialog__actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 16px;
}
</style>
