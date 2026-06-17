<script setup lang="ts">
import type { CSSProperties } from "vue"

defineProps<{
  open: boolean
  style?: CSSProperties
}>()
</script>

<template>
  <Teleport to="body">
    <Transition name="prompt-footer-dropdown">
      <div
        v-if="open"
        class="prompt-footer-dropdown-anchor"
        :style="style"
        @click.stop
      >
        <slot />
      </div>
    </Transition>
  </Teleport>
</template>
