<template>
  <div
    ref="rootRef"
    data-component="markdown"
    :class="props.class"
    :data-message-id="props.messageId || undefined"
    :data-part-type="props.partType || undefined"
    v-bind="attrs"
  />
</template>

<script setup lang="ts">
import { Encode } from "../../shared/agutils/Encode"
import { marked } from "marked"
import { inject, onUnmounted, ref, useAttrs, watch } from "vue"
import { MarkedContext } from "../context/MarkedContext"
import type { I18nLike } from "../../shared/types/i18n"
import { ChartHost } from "../chart/ChartHost"
import { A2uiHost } from "../a2ui/A2uiHost"
import { Morphdom } from "./Morphdom"
import { PostMorphCharts } from "../chart/PostMorphCharts"
import { PostMorphA2ui } from "../a2ui/PostMorphA2ui"
import { PreMorphA2ui } from "../a2ui/PreMorphA2ui"
import { PostMorphTables } from "../table/PostMorphTables"
import { PreMorphTables } from "../table/PreMorphTables"
import { RenderCache } from "./RenderCache"
import { Sanitize } from "./Sanitize"
import { TableIdentity } from "../table/TableIdentity"
import { TableSetup } from "../table/TableSetup"
import { TableStream, type TableScrollState } from "../table/TableStream"
import "win-design-a2ui-vue/dist/win-design-a2ui-vue.css"
import "win-design-next/dist/index.css"
import "win-design-ai/dist/index.css"

const props = defineProps<{
  text: string
  cacheKey?: string
  class?: string
  /** 所属 assistant turn 的 messageId（用于 a2ui 通道锁） */
  messageId?: string
  /** 当前 part 类型：reasoning / text / tool / unknown（用于 a2ui 通道锁） */
  partType?: "reasoning" | "text" | "tool" | "unknown"
}>()
const attrs = useAttrs()

const i18n = inject<I18nLike>("i18n", { locale: "zh-CN", t: (k: string) => k })

function getMarked() {
  try {
    return MarkedContext.use() as { parse: (markdown: string) => Promise<string> }
  } catch {
    return { parse: async (markdown: string) => String(await marked.parse(markdown, { async: true })) }
  }
}

const rootRef = ref<HTMLDivElement | null>(null)
const html = ref("")

const tableSignatures = new Map<HTMLTableElement, { signature: string; stableCount: number; lastUpdate: number }>()
const tableScrollState = new Map<HTMLElement, TableScrollState>()

const chartPipe = { lastRoot: null as HTMLDivElement | null, cleanup: undefined as (() => void) | undefined }
const a2uiPipe = { lastRoot: null as HTMLDivElement | null, cleanup: undefined as (() => void) | undefined }

let copySetupTimer: ReturnType<typeof setTimeout> | undefined
let copyCleanup: (() => void) | undefined
let tableCleanup: (() => void) | undefined
let tableObserver: MutationObserver | undefined
const disposers: (() => void)[] = []

function registerCleanup(fn: () => void) {
  disposers.push(fn)
}

function teardownRun() {
  for (const d of disposers.splice(0)) d()
  if (copySetupTimer) {
    clearTimeout(copySetupTimer)
    copySetupTimer = undefined
  }
  if (copyCleanup) {
    copyCleanup()
    copyCleanup = undefined
  }
  if (tableCleanup) {
    tableCleanup()
    tableCleanup = undefined
  }
  chartPipe.cleanup?.()
  chartPipe.cleanup = undefined
  a2uiPipe.cleanup?.()
  a2uiPipe.cleanup = undefined
  if (tableObserver) {
    tableObserver.disconnect()
    tableObserver = undefined
  }
}

watch(
  () => props.text,
  async (markdown) => {
    if (typeof document === "undefined") {
      html.value = ""
      return
    }
    const hash = Encode.checksum(markdown)
    const key = props.cacheKey ?? hash
    if (key && hash) {
      const cached = RenderCache.get(key)
      if (cached && cached.hash === hash) {
        RenderCache.touch(key, cached)
        html.value = cached.html
        return
      }
    }
    const m = getMarked()
    const next = await m.parse(markdown)
    const safe = Sanitize.sanitize(next)
    if (key && hash) RenderCache.touch(key, { hash, html: safe })
    html.value = safe
  },
  { immediate: true },
)

watch(
  [() => rootRef.value, () => html.value, () => props.text, () => props.cacheKey],
  (_1, _2, onCleanup) => {
    onCleanup(teardownRun)

    const container = rootRef.value
    const content = html.value
    if (!container || typeof document === "undefined") return
    if (!content) {
      container.innerHTML = ""
      return
    }

    const chart = ChartHost.getOrCreate(container)
    const a2ui = A2uiHost.getOrCreate(container)
    if (tableObserver) {
      tableObserver.disconnect()
      tableObserver = undefined
    }

    // 在 morphdom 之前：创建 temp DOM 并预处理 A2UI / 表格
    const temp = document.createElement("div")
    temp.innerHTML = content
    const tableLabels = {
      maximize: i18n.t("ui.table.maximize"),
      minimize: i18n.t("ui.table.minimize"),
      exportExcel: i18n.t("ui.table.exportExcel"),
      exportPDF: i18n.t("ui.table.exportPDF"),
    }
    // morphdom 会永久保留 compact wrapper；每次 morph 前先迁移遗留 compact → full
    TableSetup.upgradeLegacyCompactWrappers(container, tableLabels)
    PreMorphA2ui.prepareTemp(temp, a2ui)
    const renderKey = props.cacheKey ?? Encode.checksum(props.text) ?? "markdown"
    const incomingTableCount = PreMorphTables.prepareTemp(container, temp, renderKey)

    Morphdom.apply(container, temp)
    PostMorphCharts.ensureChartSpinners(container, chart)
    PostMorphCharts.runChartPipeline({
      container,
      chart,
      sink: chartPipe,
      setupCharts: ChartHost.setupCharts,
    })
    PostMorphA2ui.ensureA2uiSpinners(container, a2ui)
    PostMorphA2ui.runA2uiPipeline({
      container,
      a2ui,
      sink: a2uiPipe,
      setupA2ui: A2uiHost.setupA2ui,
    })
    PostMorphTables.stampGeneratedTableClass(container)
    PostMorphTables.pruneEmptyAndDedupe(container)
    PostMorphTables.wrapUnwrappedTables(container)
    TableIdentity.stampStableTableIds(container, renderKey)
    const tableCleanupRef = {
      get current() {
        return tableCleanup
      },
      set current(v: (() => void) | undefined) {
        tableCleanup = v
      },
    }
    PostMorphTables.setupIfClosedTable(container, renderKey, tableLabels, tableSignatures, tableCleanupRef)
    PreMorphTables.pruneExcessLogicalTables(container, incomingTableCount)
    TableIdentity.dedupeLogicalTables(container)
    tableObserver = TableStream.attach(container, tableScrollState, registerCleanup)
    TableStream.followAllTableScrollContainers(container, tableScrollState, registerCleanup)
    if (copySetupTimer) clearTimeout(copySetupTimer)
    const copyCleanupRef = {
      get current() {
        return copyCleanup
      },
      set current(v: (() => void) | undefined) {
        copyCleanup = v
      },
    }
    copySetupTimer = setTimeout(() => {
      PostMorphTables.runDebouncedTableEnhance({
        container,
        renderKey,
        tableLabels,
        copyLabels: { copy: i18n.t("ui.message.copy"), copied: i18n.t("ui.message.copied") },
        tableSignatures,
        copyCleanup: copyCleanupRef,
        tableCleanup: tableCleanupRef,
      })
    }, 150)
  },
  { flush: "post", immediate: true },
)

onUnmounted(teardownRun)
</script>
