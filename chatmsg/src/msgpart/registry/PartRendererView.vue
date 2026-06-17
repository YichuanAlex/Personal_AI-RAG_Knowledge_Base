<script setup lang="ts">
import { computed } from "vue"
import "../entry/MessagePart" // side-effect: registers part type → component mappings
import { PartRenderer, type MessagePartProps } from "./PartRenderer"

const props = defineProps<MessagePartProps>()

const component = computed(() => PartRenderer.mapping[props.part.type])
</script>

<template>
  <component
    v-if="component"
    :is="component"
    :part="props.part"
    :message="props.message"
    :hideDetails="props.hideDetails"
    :compactToolError="props.compactToolError"
    :defaultOpen="props.defaultOpen"
  />
</template>
