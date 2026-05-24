<script setup lang="ts">
import { provide } from "vue"
import { saveQueryKey, type SaveQueryContextValue } from "./SaveQuery"

const props = defineProps<{ value: SaveQueryContextValue }>()
provide(saveQueryKey, props.value)
</script>

<template>
  <slot />
</template>
