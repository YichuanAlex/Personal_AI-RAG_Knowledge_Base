<script setup lang="ts">
import { computed, isRef, type Ref } from "vue"
import { provideDialog, type DialogApi } from "../widget/dialog/Dialog"

const props = defineProps<{
  dialog: DialogApi
  /** 渲染函数，或 createEmbeddedDialogApi 返回的 shallowRef */
  render: (() => unknown) | null | Ref<(() => unknown) | null>
}>()

provideDialog(props.dialog)

const dialogRender = computed(() => {
  const r = props.render
  if (isRef(r)) return r.value
  return r
})
</script>

<template>
  <slot />
  <Teleport to="body">
    <div
      v-if="dialogRender"
      class="session-embedded-dialog-overlay"
      @mousedown.self="dialog.close()"
    >
      <div class="session-embedded-dialog-panel" @mousedown.stop>
        <component :is="() => dialogRender!()" />
      </div>
    </div>
  </Teleport>
</template>

<style scoped>
.session-embedded-dialog-overlay {
  position: fixed;
  inset: 0;
  z-index: 100;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 16px;
  background: color-mix(in srgb, #0f172a 42%, transparent);
  backdrop-filter: blur(4px);
}

.session-embedded-dialog-panel {
  width: min(100%, 28rem);
  max-height: min(90vh, 640px);
  overflow: hidden;
  border-radius: 14px;
  background: var(--surface-raised-stronger-non-alpha, #ffffff);
  box-shadow:
    0 0 0 1px color-mix(in srgb, #0f172a 6%, transparent),
    0 24px 64px color-mix(in srgb, #0f172a 22%, transparent);
  animation: session-embedded-dialog-in 0.22s ease-out;
}

@keyframes session-embedded-dialog-in {
  from {
    opacity: 0;
    transform: translateY(8px) scale(0.98);
  }
  to {
    opacity: 1;
    transform: translateY(0) scale(1);
  }
}
</style>
