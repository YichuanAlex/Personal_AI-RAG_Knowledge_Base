<template>
  <div data-slot="session-turn-actions">
    <button
      type="button"
      data-component="icon-button"
      data-variant="ghost"
      data-size="normal"
      class="cursor-pointer"
      :title="copiedVal ? '已复制' : '复制'"
      :aria-label="copiedVal ? '已复制' : '复制'"
      @mousedown.prevent
      @click.stop="handleCopy"
    >
      <Icon :name="copiedVal ? 'check' : 'copy'" size="small" />
    </button>

    <button
      v-if="onSaveLocal"
      type="button"
      data-component="icon-button"
      data-variant="ghost"
      data-size="normal"
      class="cursor-pointer"
      title="保存为 Markdown"
      aria-label="保存为 Markdown"
      @mousedown.prevent
      @click.stop="onSaveLocal(messageID)"
    >
      <Icon name="markdown" size="normal" />
    </button>

    <button
      v-if="onExportDocx"
      type="button"
      data-component="icon-button"
      data-variant="ghost"
      data-size="normal"
      class="cursor-pointer"
      title="导出 Word"
      aria-label="导出 Word"
      @mousedown.prevent
      @click.stop="onExportDocx(messageID)"
    >
      <Icon name="word" size="normal" />
    </button>

    <button
      v-if="onExportPdf"
      type="button"
      data-component="icon-button"
      data-variant="ghost"
      data-size="normal"
      class="cursor-pointer"
      title="导出 PDF"
      aria-label="导出 PDF"
      @mousedown.prevent
      @click.stop="onExportPdf(messageID)"
    >
      <Icon name="pdf" size="normal" />
    </button>

    <button
      v-if="onShare"
      type="button"
      data-component="icon-button"
      data-variant="ghost"
      data-size="normal"
      class="cursor-pointer"
      title="分享"
      aria-label="分享"
      @mousedown.prevent
      @click.stop="onShare(messageID)"
    >
      <Icon name="share-network" size="small" />
    </button>

    <button
      v-if="onExtractSql"
      type="button"
      data-component="icon-button"
      data-variant="ghost"
      data-size="normal"
      class="cursor-pointer"
      title="另存为常用查询"
      aria-label="另存为常用查询"
      @mousedown.prevent
      @click.stop="onExtractSql(messageID)"
    >
      <Icon name="code" size="small" />
    </button>
  </div>
</template>

<script setup lang="ts">
import { computed, unref, type Ref } from "vue"
import Icon from "../widget/icon/Icon.vue"

const props = defineProps<{
  messageID: string
  copied: Ref<boolean> | boolean
  handleCopy: () => void
  onSaveLocal?: (messageID: string) => void
  onExportDocx?: (messageID: string) => void
  onExportPdf?: (messageID: string) => void
  onShare?: (messageID: string) => void
  onExtractSql?: (messageID: string) => void
}>()

const copiedVal = computed(() => unref(props.copied))
</script>
