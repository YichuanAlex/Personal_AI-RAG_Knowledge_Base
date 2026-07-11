<script setup lang="ts">
import { computed } from 'vue'
import { renderChunkMd } from '../../composables/useMarkdown'

const props = defineProps<{ content: string; docId?: string }>()
const html = computed(() => renderChunkMd(props.content, props.docId))
</script>

<template>
  <div class="md-chunk" v-html="html" />
</template>