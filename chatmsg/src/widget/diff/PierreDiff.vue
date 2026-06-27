<template>
  <div ref="hostRef" data-component="pierre-diff" class="pierre-diff-host rounded border border-zinc-200 overflow-hidden" />
</template>

<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, watch } from "vue"
import {
  FileDiff,
  getFiletypeFromFileName,
  isHighlighterLoaded,
  preloadHighlighter,
} from "@pierre/diffs"
// @pierre/diffs 的 core CSS（含红绿行背景、行号、header 等样式），通过 vite alias 直连物理路径
import pierreStyle from "@pierre/diffs/style"

interface FileContentsLike {
  name: string
  contents: string
  lang?: string
}

const props = defineProps<{
  before: FileContentsLike
  after: FileContentsLike
}>()

const hostRef = ref<HTMLElement | null>(null)
let instance: FileDiff | null = null
let styleSheet: CSSStyleSheet | null = null

function toFile(f: FileContentsLike) {
  const lang = f.lang ?? getFiletypeFromFileName(f.name ?? "")
  return { name: f.name ?? "", contents: f.contents ?? "", lang } as never
}

function resolveThemeType(): "light" | "dark" {
  if (typeof document === "undefined") return "light"
  return document.documentElement.classList.contains("dark") ? "dark" : "light"
}

async function ensureHighlighter() {
  if (isHighlighterLoaded()) return
  const lang = getFiletypeFromFileName(props.after?.name ?? props.before?.name ?? "")
  try {
    await preloadHighlighter({ themes: ["pierre-light", "pierre-dark"], langs: [lang] })
  } catch {
    /* 高亮器加载失败时退化为纯文本 diff，不阻断渲染 */
  }
}

function mountInstance() {
  const host = hostRef.value
  if (!host || instance) return
  // 在 host 上开启 shadow DOM，并注入 @pierre/diffs 的 core CSS
  let shadow: ShadowRoot
  if (host.shadowRoot) {
    shadow = host.shadowRoot
  } else {
    shadow = host.attachShadow({ mode: "open" })
  }
  if (styleSheet == null) {
    styleSheet = new CSSStyleSheet()
    styleSheet.replaceSync(`@layer base, theme, unsafe;\n@layer base {\n${pierreStyle}\n}`)
  }
  shadow.adoptedStyleSheets = [styleSheet]

  instance = new FileDiff(
    {
      diffStyle: "unified",
      themeType: resolveThemeType(),
      overflow: "scroll",
      diffIndicators: "bars",
      // 外层工具卡片(BasicTool/DiffsAccordionView)已提供文件名与 +N -M 统计，
      // 禁用 @pierre/diffs 自带的 file header，避免标题与统计重复渲染。
      disableFileHeader: true,
    } as never,
    undefined,
    true,
  )
  instance.hydrate({
    oldFile: toFile(props.before),
    newFile: toFile(props.after),
    fileContainer: host,
  } as never)
}

onMounted(async () => {
  await ensureHighlighter()
  mountInstance()
})

watch(
  () => [props.before, props.after],
  () => {
    if (!instance) return
    instance.render({
      oldFile: toFile(props.before),
      newFile: toFile(props.after),
      forceRender: true,
    } as never)
  },
  { deep: true },
)

onBeforeUnmount(() => {
  instance?.cleanUp()
  instance = null
  styleSheet = null
})
</script>
