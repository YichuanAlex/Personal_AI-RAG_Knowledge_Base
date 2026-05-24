<script setup lang="ts">
const props = withDefaults(
  defineProps<{
    variant?: "primary" | "secondary" | "ghost"
    size?: "small" | "large"
    type?: "button" | "submit"
    disabled?: boolean
    class?: string
  }>(),
  { variant: "secondary", size: "large", type: "button", disabled: false, class: "" },
)
const emit = defineEmits<{ click: [e: MouseEvent] }>()
</script>

<template>
  <button
    :type="props.type"
    :disabled="props.disabled"
    :class="[
      'rounded-md px-3 py-1.5 text-sm border',
      props.variant === 'primary' && 'bg-blue-600 text-white border-blue-600',
      props.variant === 'secondary' && 'bg-neutral-100 border-neutral-300',
      props.variant === 'ghost' && 'bg-transparent border-transparent',
      props.class,
    ]"
    @click="emit('click', $event)"
  >
    <slot />
  </button>
</template>
