<template>
  <div data-component="file-preview-toolbar" class="file-preview-toolbar">
    <button
      type="button"
      class="file-preview-toolbar__btn"
      :title="t('ui.messagePart.filePreview.enlarge')"
      @click="emit('enlarge')"
    >
      <Icon name="expand" size="small" />
      <span>{{ t("ui.messagePart.filePreview.enlarge") }}</span>
    </button>
    <button
      type="button"
      class="file-preview-toolbar__btn"
      :title="t('ui.messagePart.filePreview.export')"
      @click="emit('export')"
    >
      <Icon name="download" size="small" />
      <span>{{ t("ui.messagePart.filePreview.export") }}</span>
    </button>
  </div>
</template>

<script setup lang="ts">
import Icon from "../../../widget/icon/Icon.vue"
import { useI18n } from "../../../widget/context"

const emit = defineEmits<{
  enlarge: []
  export: []
}>()

const { t } = useI18n()
</script>

<style scoped>
.file-preview-toolbar {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
}

.file-preview-toolbar__btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 2px 8px;
  border: 1px solid var(--border-weaker-base, rgb(228 228 231));
  border-radius: 6px;
  background: var(--surface-base, #fff);
  color: var(--text-weak, rgb(82 82 91));
  font-size: 12px;
  line-height: 1.4;
  white-space: nowrap;
  cursor: pointer;
  transition: background-color 0.15s ease, color 0.15s ease, border-color 0.15s ease;
}

.file-preview-toolbar__btn:hover {
  background: var(--surface-inset-base, rgb(250 250 250));
  color: var(--text-base, rgb(39 39 42));
  border-color: var(--border-base, rgb(212 212 216));
}
</style>
