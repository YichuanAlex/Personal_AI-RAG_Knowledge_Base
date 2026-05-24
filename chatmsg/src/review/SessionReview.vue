<script setup lang="ts">
import { computed } from "vue"
import type { SessionReviewProps } from "./session-review-types"

const props = defineProps<SessionReviewProps>()
const rootClass = computed(() => [props.class, props.classList])
</script>

<template>
  <div data-component="session-review" :class="rootClass">
    <div v-for="d in props.diffs" :key="d.file" class="border-b border-border-weak-base py-2 text-sm text-text-weak">
      {{ d.file }}
    </div>
  </div>
</template>
