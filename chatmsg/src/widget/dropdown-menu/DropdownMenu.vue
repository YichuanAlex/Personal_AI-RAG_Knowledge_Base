<script setup lang="ts">
import { ref } from "vue"
const open = defineModel<boolean>("open", { default: false })
defineProps<{ onOpenChange?: (o: boolean) => void }>()
const emit = defineEmits<{ "update:open": [boolean] }>()
function setOpen(v: boolean) {
  open.value = v
  emit("update:open", v)
}
defineExpose({ setOpen })
</script>

<template>
  <div class="relative">
    <slot name="trigger" :open="open" :set-open="setOpen" />
    <div v-if="open" class="absolute right-0 z-50 mt-1 min-w-[10rem] rounded border bg-white p-1 shadow dark:bg-neutral-900">
      <slot :close="() => setOpen(false)" />
    </div>
  </div>
</template>
