<script setup lang="ts">
import { scoreColor } from '../../composables/useKnowledgeApi'
import MarkdownBlock from './MarkdownBlock.vue'

defineProps<{
  rank: number
  score: number
  docLabel: string
  content: string
  docId?: string
  maxContent?: number
}>()
</script>

<template>
  <div class="rt-card">
    <div class="rt-card-header">
      <span class="rt-rank">#{{ rank }}</span>
      <span class="rt-score" :style="{ color: scoreColor(score) }">{{ score.toFixed(4) }}</span>
      <span class="tag rt-docid">{{ docLabel }}</span>
    </div>
    <div class="rt-card-body">
      <MarkdownBlock :content="maxContent != null ? content.slice(0, maxContent) + (content.length > maxContent ? '...' : '') : content" :doc-id="docId" />
    </div>
  </div>
</template>