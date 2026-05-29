<template>
  <div data-component="tool-part-wrapper">
    <ReadonlyPart :part="partLike" />
  </div>
</template>

<script setup lang="ts">
import { computed } from "vue"
import type { Part as PartType, PluginField } from "../../shared/sdk"
import ReadonlyPart from "../plugin/ReadonlyPart.vue"
import type { MessagePartProps } from "../registry/PartRenderer"

const props = defineProps<MessagePartProps>()

const partLike = computed(() => {
  const p = props.part as PartType & {
    requestID?: string
    pluginID: string
    title: string
    description?: string
    submitLabel?: string
    fields: PluginField[]
    metadata?: Record<string, unknown>
  }
  return p
})
</script>