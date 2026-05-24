<script setup lang="ts">
import { SessionSyncEndpoint } from "./SessionSyncEndpoint"
import type { Ref } from "vue"

const props = defineProps<{
  getSessionHeaderBase: (() => string) | Ref<string>
}>()

SessionSyncEndpoint.provideGetter(props.getSessionHeaderBase)
</script>

<template>
  <slot />
</template>
