<template>
  <div data-slot="session-turn-actions" class="flex flex-wrap gap-1">
    <button
      type="button"
      :title="copiedVal ? '已复制' : '复制'"
      class="rounded border border-zinc-200 px-2 py-0.5 text-xs"
      @mousedown.prevent
      @click.stop="handleCopy"
    >
      {{ copiedVal ? "✓" : "⎘" }}
    </button>
    <button
      v-if="onSaveLocal"
      type="button"
      title="保存"
      class="rounded border border-zinc-200 px-2 py-0.5 text-xs"
      @mousedown.prevent
      @click.stop="onSaveLocal(messageID)"
    >
      💾
    </button>
    <button
      v-if="onExportDocx"
      type="button"
      title="导出 Word"
      class="rounded border border-zinc-200 px-2 py-0.5 text-xs"
      @mousedown.prevent
      @click.stop="onExportDocx(messageID)"
    >
      W
    </button>
    <button
      v-if="onExportPdf"
      type="button"
      title="导出 PDF"
      class="rounded border border-zinc-200 px-2 py-0.5 text-xs"
      @mousedown.prevent
      @click.stop="onExportPdf(messageID)"
    >
      PDF
    </button>
    <button
      v-if="onShare"
      type="button"
      title="分享"
      class="rounded border border-zinc-200 px-2 py-0.5 text-xs"
      @mousedown.prevent
      @click.stop="onShare(messageID)"
    >
      🔗
    </button>
    <button
      v-if="onExtractSql"
      type="button"
      title="另存为常用查询"
      class="rounded border border-zinc-200 px-2 py-0.5 text-xs"
      @mousedown.prevent
      @click.stop="onExtractSql(messageID)"
    >
      &lt;/&gt;
    </button>
    <button
      type="button"
      title="有用"
      class="rounded border border-zinc-200 px-2 py-0.5 text-xs"
      :class="feedbackVal === 'up' ? 'ring-1 ring-zinc-400' : ''"
      @mousedown.prevent
      @click.stop="onThumbs('up')"
    >
      👍
    </button>
    <button
      type="button"
      title="无用"
      class="rounded border border-zinc-200 px-2 py-0.5 text-xs"
      :class="feedbackVal === 'down' ? 'ring-1 ring-zinc-400' : ''"
      @mousedown.prevent
      @click.stop="onThumbs('down')"
    >
      👎
    </button>
  </div>
</template>

<script setup lang="ts">
import { computed, unref, type Ref } from "vue"

const props = defineProps<{
  messageID: string
  copied: Ref<boolean> | boolean
  feedback: Ref<"up" | "down" | null> | "up" | "down" | null
  setFeedback: (v: "up" | "down" | null) => void
  handleCopy: () => void
  onSaveLocal?: (messageID: string) => void
  onExportDocx?: (messageID: string) => void
  onExportPdf?: (messageID: string) => void
  onShare?: (messageID: string) => void
  onExtractSql?: (messageID: string) => void
  onThumbsUp?: (messageID: string) => void
  onThumbsDown?: (messageID: string) => void
}>()

const copiedVal = computed(() => unref(props.copied))
const feedbackVal = computed(() => unref(props.feedback) as "up" | "down" | null)

function onThumbs(dir: "up" | "down") {
  const cur = feedbackVal.value
  if (dir === "up") {
    const next = cur === "up" ? null : "up"
    props.setFeedback(next)
    if (next === "up") props.onThumbsUp?.(props.messageID)
  } else {
    const next = cur === "down" ? null : "down"
    props.setFeedback(next)
    if (next === "down") props.onThumbsDown?.(props.messageID)
  }
}
</script>
