<template>
  <div
    v-if="message.role === 'user' && isUser"
    data-component="user-message"
    :data-expanded="expanded"
    :data-can-expand="canExpand"
  >
    <div
      v-if="imageAttachments.length || documentRows.length"
      data-slot="user-message-attachments"
      class="mb-2 flex flex-wrap gap-2"
    >
      <div
        v-for="(file, i) in imageAttachments"
        :key="'img-' + i"
        data-slot="user-message-attachment"
        data-type="image"
        @click="file.url && (preview = { url: file.url, alt: file.filename })"
      >
        <img
          v-if="file.url"
          data-slot="user-message-attachment-image"
          :src="file.url"
          :alt="file.filename ?? t('ui.message.attachment.alt')"
          class="max-h-24 cursor-pointer rounded border border-border-weak-base"
        />
      </div>
      <div
        v-for="(row, i) in documentRows"
        :key="'doc-' + i"
        data-slot="user-message-file-card"
        data-type="document"
        class="user-message-file-card flex max-w-[min(100%,20rem)] min-w-[12rem] items-stretch gap-3 rounded-lg border border-border-weak-base bg-background-weaker-base px-3 py-2"
        role="group"
        :aria-label="t('ui.message.fileCard.aria', { name: documentRowFilename(row) })"
      >
        <div
          class="flex h-10 w-10 shrink-0 items-center justify-center rounded-md bg-[#3b82f6]/12 text-[#2563eb]"
          aria-hidden="true"
        >
          <Icon :name="documentRowIcon(row)" size="small" />
        </div>
        <div class="min-w-0 flex-1 py-0.5">
          <div class="truncate text-sm font-semibold text-text-base" :title="documentRowFilename(row)">
            {{ documentRowFilename(row) }}
          </div>
          <div class="mt-0.5 truncate text-xs text-text-weak">
            {{ documentRowMeta(row) }}
          </div>
        </div>
      </div>
    </div>
    <div v-if="text" data-slot="user-message-with-actions">
      <div
        data-slot="user-message-text"
        :class="!expanded && canExpand ? 'line-clamp-5' : ''"
        :ref="(el) => setTextRef(el as HTMLDivElement | null)"
        @click="toggleExpanded"
      >
        <HighlightedText :text="text" :references="inlineFiles" :agents="agentParts" />
        <button
          v-if="canExpand"
          data-slot="user-message-expand"
          type="button"
          :aria-label="expanded ? t('ui.message.collapse') : t('ui.message.expand')"
          @click.stop="toggleExpanded"
        >
          <Icon name="chevron-down" size="small" />
        </button>
      </div>
      <div data-slot="user-message-actions-wrapper">
        <button
          v-if="onSaveAsQuery"
          type="button"
          class="rounded border border-zinc-200 px-1.5 text-xs"
          :title="'保存为查询'"
          @mousedown.prevent
          @click.stop="onSaveAsQuery(userMsg.id)"
        >
          &lt;/&gt;
        </button>
        <button
          type="button"
          data-slot="user-message-copy-button"
          :title="copied ? t('ui.message.copied') : t('ui.message.copy')"
          :aria-label="copied ? t('ui.message.copied') : t('ui.message.copy')"
          @click.stop="handleCopy"
        >
          <Icon :name="copied ? 'check-small' : 'copy'" size="small" />
        </button>
      </div>
    </div>
  </div>
  <div v-else-if="message.role === 'assistant' && isAssistant" data-component="assistant-parts">
    <PartRendererView
      v-for="p in assistantParts"
      :key="p.id"
      :part="p"
      :message="(message as any)"
      :default-open="toolDefaultOpen(p)"
    />
  </div>
  <div
    v-if="preview"
    class="fixed inset-0 z-50 flex items-center justify-center bg-black/60 p-4"
    @click.self="preview = null"
  >
    <img :src="preview.url" :alt="preview.alt" class="max-h-full max-w-full" />
  </div>
</template>

<script setup lang="ts">
import { computed, inject, onMounted, ref, watch } from "vue"
import { useResizeObserver } from "@vueuse/core"
import {
  type AgentPart,
  type FilePart,
  type Part as PartType,
  type TextPart,
  type ToolPart,
  type UserMessage,
} from "../../shared/sdk"
import type { MessageProps } from "../registry/PartRenderer"
import HighlightedText from "../../sesturn/HighlightedTextView.vue"
import Icon from "../../widget/icon/Icon.vue"
import { useLanguage } from "../../runtime/i18n/LanguageContext"
import PartRendererView from "../registry/PartRendererView.vue"
import { estimateBytesFromDataUrl, fileExtDisplayLabel, formatBytes } from "./formatBytes"

const VIRTUAL_ATTACH_PREFIX = /^【附件：([^】]+)】/

type DocumentRow =
  | { kind: "file"; part: FilePart }
  | { kind: "virtual"; filename: string }

const props = defineProps<MessageProps>()

const i18n = useLanguage()
const t = (k: string, params?: Record<string, string | number>) => i18n.t(k, params)

const onSaveAsQuery = inject<((id: string) => void) | undefined>("onSaveAsQuery", undefined)

const isUser = computed(() => props.message.role === "user")
const isAssistant = computed(() => props.message.role === "assistant")
const userMsg = computed(() => props.message as UserMessage)

const assistantParts = computed((): PartType[] =>
  props.parts.filter((x) => x.type !== "tool" || (x as ToolPart).tool !== "todo_get") as PartType[],
)

const message = computed(() => props.message)

function toolDefaultOpen(p: PartType) {
  return props.toolDefaultOpen?.(p)
}

const textPart = computed(
  () => props.parts?.find((p) => p.type === "text" && !(p as TextPart).synthetic) as TextPart | undefined,
)
const text = computed(() => textPart.value?.text || "")

const files = computed(() => (props.parts?.filter((p) => p.type === "file") as FilePart[]) ?? [])

function isInlineWorkspaceFile(f: FilePart): boolean {
  return f.source?.text?.start !== undefined
}

/** 工作区行内引用类 file，交给 HighlightedText，不作为上传文档卡片 */
const inlineFiles = computed(() =>
  files.value.filter((f) => {
    const mime = f.mime
    return !mime.startsWith("image/") && mime !== "application/pdf" && f.source?.text?.start !== undefined
  }),
)

const imageAttachments = computed(() =>
  files.value.filter((f) => f.mime.startsWith("image/") && f.url),
)

const documentFileParts = computed(() =>
  files.value.filter((f) => {
    if (f.mime.startsWith("image/")) return false
    if (isInlineWorkspaceFile(f)) return false
    return true
  }),
)

/** 纯文本中的 docx 附件标记（无 file part 时补一条展示用虚拟卡片） */
const virtualAttachmentFilename = computed((): string | null => {
  const raw = textPart.value?.text ?? ""
  const m = raw.match(VIRTUAL_ATTACH_PREFIX)
  const name = m?.[1]?.trim()
  if (!name) return null
  if (!/\.docx$/i.test(name)) return null
  return name
})

const documentRows = computed((): DocumentRow[] => {
  const rows: DocumentRow[] = documentFileParts.value.map((part) => ({ kind: "file" as const, part }))
  const v = virtualAttachmentFilename.value
  if (v && documentFileParts.value.length === 0) {
    rows.push({ kind: "virtual", filename: v })
  }
  return rows
})

const agentParts = computed(() => (props.parts?.filter((p) => p.type === "agent") as AgentPart[]) ?? [])

function filePartDisplaySize(f: FilePart): string {
  const url = f.url
  if (typeof url === "string" && url.startsWith("data:")) {
    const est = estimateBytesFromDataUrl(url)
    if (est != null) return formatBytes(est)
  }
  return "—"
}

function extLabelForFilePart(f: FilePart): string {
  const fromName = fileExtDisplayLabel(f.filename ?? "")
  if (fromName) return fromName
  const mime = f.mime
  if (mime === "application/pdf") return "PDF"
  if (mime === "application/vnd.openxmlformats-officedocument.wordprocessingml.document") return "DOCX"
  if (mime === "application/msword") return "DOC"
  const tail = mime.split("/").pop()
  return tail ? tail.toUpperCase() : "FILE"
}

function documentRowFilename(row: DocumentRow): string {
  return row.kind === "file" ? (row.part.filename ?? row.part.mime) : row.filename
}

function documentRowMeta(row: DocumentRow): string {
  if (row.kind === "virtual") {
    const ext = fileExtDisplayLabel(row.filename) ?? "DOCX"
    return `${ext} · —`
  }
  const f = row.part
  return `${extLabelForFilePart(f)} · ${filePartDisplaySize(f)}`
}

function documentRowIcon(row: DocumentRow): "form" | "code-lines" {
  if (row.kind === "virtual") return "form"
  const mime = row.part.mime
  if (mime === "text/plain") return "code-lines"
  return "form"
}

const expanded = ref(false)
const canExpand = ref(false)
const copied = ref(false)
const textRef = ref<HTMLDivElement | null>(null)
const preview = ref<{ url: string; alt?: string } | null>(null)

function setTextRef(el: HTMLDivElement | null) {
  textRef.value = el
}

useResizeObserver(textRef, () => updateCanExpand())

function updateCanExpand() {
  const el = textRef.value
  if (!el) return
  if (expanded.value) return
  canExpand.value = el.scrollHeight > el.clientHeight + 2
}

watch(text, () => {
  requestAnimationFrame(updateCanExpand)
})

function toggleExpanded() {
  if (!canExpand.value) return
  expanded.value = !expanded.value
  requestAnimationFrame(updateCanExpand)
}

async function handleCopy() {
  if (!text.value) return
  await navigator.clipboard.writeText(text.value)
  copied.value = true
  setTimeout(() => {
    copied.value = false
  }, 2000)
}

onMounted(() => {
  requestAnimationFrame(updateCanExpand)
})
</script>
