<template>
  <div
    v-if="shouldShowViewport"
    data-component="turn-process-viewport"
    :data-collapsed="isCollapsed ? '' : undefined"
    :data-expanded="!isCollapsed ? '' : undefined"
    :data-working="working ? '' : undefined"
    :data-user-pinned="viewportExpanded ? '' : undefined"
    :data-awaiting-content="isAwaitingContent ? '' : undefined"
    :data-header-phase="headerPhase !== 'settled' ? headerPhase : undefined"
    :data-has-process-errors="hasProcessErrors ? '' : undefined"
    :data-auto-collapse="isAutoCollapsing ? '' : undefined"
  >
    <div
      data-slot="turn-process-glass-surface"
      data-layout="td-panel"
      :data-panel-collapsed="isCollapsed ? '' : undefined"
      :data-awaiting-content="!isCollapsed && isAwaitingContent ? '' : undefined"
    >
      <button
        type="button"
        data-slot="turn-process-panel-header"
        :aria-expanded="!isCollapsed"
        :aria-label="headerAriaLabel"
        :title="collapsedSummaryTitle"
        @click.stop="onPanelHeaderClick"
      >
        <span data-slot="turn-process-panel-header-leading" aria-hidden="true">
          <span v-if="headerDotState === 'done'" data-slot="turn-process-panel-header-icon">
            <Icon name="brain" size="small" />
          </span>
          <span v-else data-slot="turn-process-panel-status-dot" :data-state="headerDotState" />
        </span>
        <span data-slot="turn-process-panel-header-text">
          <span data-slot="turn-process-panel-header-main">{{ mainTitle }}</span>
          <template v-if="headerDisplaySubtitle">
            <span data-slot="turn-process-panel-header-sep" aria-hidden="true">·</span>
            <span
              data-slot="turn-process-panel-header-sub"
              :data-shimmer="showHeaderSubtitleShimmer ? '' : undefined"
              :title="headerSubtitleTooltip"
            >{{ headerDisplaySubtitle }}</span>
          </template>
        </span>
        <span data-slot="turn-process-panel-header-chevron" aria-hidden="true">
          <Icon name="chevron-down" size="small" />
        </span>
      </button>

      <div
        v-if="showBodyShell"
        data-slot="turn-process-panel-body-shell"
        :data-panel-body-collapsed="isCollapsed ? '' : undefined"
        :aria-hidden="isCollapsed ? true : undefined"
      >
        <div data-slot="turn-process-panel-body-inner">
          <div data-slot="turn-process-panel-body">
            <div
              data-slot="turn-process-viewport-scroll"
              data-scrollable
              :ref="setScrollRef"
              @scroll="handleProcessScroll"
              @wheel="handleProcessWheel"
              @pointerdown="handleProcessPointerDown"
            >
              <slot />
              <ThinkingShimmerView
                v-if="isAwaitingContent"
                :working="true"
                :visible-count="0"
                awaiting-prompt
              />
            </div>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, provide, ref, watch, nextTick, onUnmounted } from "vue"
import type { AssistantMessage, Part as PartType } from "../shared/sdk/client"
import { useLanguage } from "../runtime/i18n/LanguageContext"
import { ProgrammaticScrollMark } from "../shared/scroll/ProgrammaticScrollMark"
import Icon from "../widget/icon/Icon.vue"
import ThinkingShimmerView from "./ThinkingShimmerView.vue"
import {
  appendProcessSummaryHint,
  buildProcessCollapsedSummary,
  isProcessSummaryEmptyLine,
  resolveCollapsedProcessSummary,
  UI_HEADER_PROCESS_SUMMARY_OPTIONS,
} from "./turnActivitySummary"
import { resolveAwaitingFirstFrameSubtitle, isAwaitingModelResponse } from "./turnPhaseStats"
import type { ProcessHeaderPhase } from "./turnProcessHeader"
import { hasDurableProcessParts } from "./turnProcessArchive"
import { resolveProcessPanelExpanded, resolveProcessPanelCollapsed, shouldClearUserOverrideForAutoCollapse, type ProcessPanelUserOverride } from "./turnProcessViewportState"
import { turnProcessPanelExpandedKey, turnProcessPinScrollKey } from "./turnProcessViewportContext"
import type { ProcessPartErrorMap } from "./turnProcessPartErrorContext"
import { turnProcessPartErrorKey } from "./turnProcessPartErrorContext"

const props = defineProps<{
  working: boolean
  /** 会话是否仍在推理/流式（仅此时刷新分阶段耗时） */
  sessionWorking?: boolean
  /** 本 turn 是否仍在流式输出（用于禁止过程条在步骤切换时自动收起） */
  globalWorking?: boolean
  /** 下方已有 ask/A2UI 常显区：流式中也允许收起 */
  interactionDeliverablesBelow?: boolean
  processSettled: boolean
  hasContent: boolean
  flatItems: { messageID: string; message: AssistantMessage; part: PartType }[]
  assistantMessages: AssistantMessage[]
  /** 用户消息 created，过程摘要无 part 时间戳时回退为整轮耗时 */
  userMessageCreated?: unknown
  seedPartErrors?: ProcessPartErrorMap
  headerPhase?: ProcessHeaderPhase
  headerSubtitle?: string
  /** turn 快照摘要：live 摘要被压缩清空时兜底 */
  pinnedCollapsedSummary?: string
  headerDotActive?: boolean
  showHeaderSubtitleShimmer?: boolean
  compactPhase?: import("../session/SessionDataContext").SessionCompactPhase | null
  allPartsByMessage?: Record<string, PartType[] | undefined>
  /** 最终回复已开始（精简视口 deliverable 区） */
  hasFinalResponse?: boolean
}>()

const registeredPartErrors = ref<ProcessPartErrorMap>({})

const partErrors = computed<ProcessPartErrorMap>(() => ({
  ...props.seedPartErrors,
  ...registeredPartErrors.value,
}))

function registerPartError(partId: string, message: string) {
  const trimmed = message.trim()
  if (!partId || !trimmed) return
  registeredPartErrors.value = { ...registeredPartErrors.value, [partId]: trimmed }
}

function unregisterPartError(partId: string) {
  if (!partId || !registeredPartErrors.value[partId]) return
  const next = { ...registeredPartErrors.value }
  delete next[partId]
  registeredPartErrors.value = next
}

provide(turnProcessPartErrorKey, {
  partErrors,
  registerPartError,
  unregisterPartError,
})

const hasProcessErrors = computed(() => Object.keys(partErrors.value).length > 0)

watch(
  () => props.seedPartErrors,
  () => {
    registeredPartErrors.value = {}
  },
)

const lang = useLanguage()
const t = (k: string, params?: Record<string, string | number>) => lang.t(k, params)

const userOverride = ref<ProcessPanelUserOverride>(null)
const autoExpandedPref = ref(false)
/** 用户展开子项（推理详情、工具组等）→ 放宽视口高度，仍自动贴底 */
const userExpandedViewport = ref(false)
/** 用户手动滚动离开底部 → 暂停贴底，保留当前阅读位置 */
const userScrollPinned = ref(false)
const scrollRef = ref<HTMLElement | null>(null)

/** 子项展开：仅放宽高度，不暂停贴底 */
function expandProcessViewport() {
  userExpandedViewport.value = true
  nextTick(scheduleFollowProcessScroll)
}

provide(turnProcessPinScrollKey, expandProcessViewport)

/** 是否使用较高视口（展开子项或手动滚动后） */
const viewportExpanded = computed(() => userExpandedViewport.value || userScrollPinned.value)

const scrollBottomThreshold = 24
/** 取消 pin 的迟滞阈值：比 pin 阈值更宽松，防止在边界附近反复振荡 */
const unpinThreshold = 48
/** 检测用户真实滚动的最小 scrollTop 变化量（px），低于此值视为布局变化引起的被动滚动 */
const userScrollMinDelta = 3

let resizeObserver: ResizeObserver | undefined
let mutationObserver: MutationObserver | undefined
let followScrollTimer: ReturnType<typeof setInterval> | undefined
let followScrollRaf: number | undefined
let lastKnownScrollTop = 0
let lastFollowScrollHeight = 0

const AUTO_COLLAPSE_MS = 480
const isAutoCollapsing = ref(false)
/** 收起瞬间冻结的摘要，避免动画结束后 reactive 摘要源切换导致副标题闪灭 */
const collapsedSummaryPin = ref<string | undefined>(undefined)
let autoCollapseEndTimer: ReturnType<typeof setTimeout> | undefined

function clearAutoCollapseTimer() {
  if (autoCollapseEndTimer !== undefined) {
    clearTimeout(autoCollapseEndTimer)
    autoCollapseEndTimer = undefined
  }
}

function startAutoCollapseAnimation() {
  isAutoCollapsing.value = true
  clearAutoCollapseTimer()
  autoCollapseEndTimer = setTimeout(() => {
    isAutoCollapsing.value = false
    autoCollapseEndTimer = undefined
  }, AUTO_COLLAPSE_MS)
}

/** 流式进行中不收起，避免过渡语只在摘要条外可见；表单常显区出现时例外 */
const canCollapse = computed(
  () =>
    props.processSettled &&
    !props.working &&
    (!props.globalWorking || props.interactionDeliverablesBelow),
)
const isCollapsed = computed(() =>
  resolveProcessPanelCollapsed({
    userOverride: userOverride.value,
    canAutoCollapse: canCollapse.value,
    autoExpandedPref: autoExpandedPref.value,
  }),
)
const hasDurableFlatItems = computed(() => hasDurableProcessParts(props.flatItems))
const showBodyShell = computed(
  () => props.hasContent || props.working || hasDurableFlatItems.value,
)
/** 结束后 reasoning 不再计入 hasContent，但 flatItems 仍应保留折叠条 */
const shouldShowViewport = computed(
  () => props.hasContent || props.working || hasDurableFlatItems.value,
)
const processPanelExpanded = computed(() => !isCollapsed.value)
provide(turnProcessPanelExpandedKey, processPanelExpanded)
/** 流式已开始但尚无过程步骤：仅展示标题行，不渲染空白内容区 */
const isAwaitingContent = computed(() => {
  void summaryTick.value
  return isAwaitingModelResponse(props.flatItems, props.assistantMessages, {
    working: props.working,
    userMessageCreated: props.userMessageCreated,
    allPartsByMessage: props.allPartsByMessage,
    hasFinalResponse: props.hasFinalResponse,
    tick: summaryTick.value,
  })
})

const sessionActive = computed(() => props.sessionWorking ?? props.working)

const summaryTick = ref(0)
watch(
  sessionActive,
  (active, _, onCleanup) => {
    if (!active) return
    const id = window.setInterval(() => {
      summaryTick.value++
    }, 1000)
    onCleanup(() => window.clearInterval(id))
  },
  { immediate: true },
)

const summaryLine = computed(() =>
  buildProcessCollapsedSummary(props.flatItems, props.assistantMessages, t, {
    userMessageCreated: props.userMessageCreated,
    useNowIfIncomplete: sessionActive.value,
    tick: summaryTick.value,
    compactPhase: props.compactPhase,
    allPartsByMessage: props.allPartsByMessage,
    ...UI_HEADER_PROCESS_SUMMARY_OPTIONS,
  }),
)

const awaitingFirstFrameSubtitle = computed(() => {
  void summaryTick.value
  if (!sessionActive.value) return undefined
  return resolveAwaitingFirstFrameSubtitle(
    props.flatItems,
    props.assistantMessages,
    t,
    {
      working: true,
      userMessageCreated: props.userMessageCreated,
      tick: summaryTick.value,
      allPartsByMessage: props.allPartsByMessage,
    },
  )
})

function pickCollapsedSummary(): string | undefined {
  return resolveCollapsedProcessSummary(
    [awaitingFirstFrameSubtitle.value, summaryLine.value, props.pinnedCollapsedSummary, props.headerSubtitle],
    t,
  )
}

const headerSummaryLine = computed(() => {
  if (isCollapsed.value) {
    const pinned = collapsedSummaryPin.value
    if (pinned && !isProcessSummaryEmptyLine(pinned, t)) return pinned
  }
  return pickCollapsedSummary()
})

const mainTitle = computed(() => t("ui.sessionTurn.process.title"))
const expandLabel = computed(() => t("ui.sessionTurn.process.expand"))
const collapseLabel = computed(() => t("ui.sessionTurn.process.collapse"))
const headerPhase = computed(() => props.headerPhase ?? "settled")

type HeaderDotState = "thinking" | "done"

const headerDotState = computed((): HeaderDotState => {
  if (props.headerDotActive) return "thinking"
  return "done"
})

const headerDisplaySubtitle = computed(() => {
  // 展开时耗时由 turn 底部 footer 展示，标题栏仅保留「推理过程」
  if (!isCollapsed.value) return undefined

  const liveSummary =
    headerSummaryLine.value && !isProcessSummaryEmptyLine(headerSummaryLine.value, t)
      ? headerSummaryLine.value
      : undefined

  if (liveSummary) return liveSummary
  return props.headerSubtitle
})

const showHeaderSubtitleShimmer = computed(() => {
  if (!isCollapsed.value) return false
  const line = headerDisplaySubtitle.value
  if (
    line &&
    headerSummaryLine.value === line &&
    !isProcessSummaryEmptyLine(line, t)
  ) {
    return false
  }
  return Boolean(props.showHeaderSubtitleShimmer)
})

const collapsedSummaryTitle = computed(() => {
  if (!isCollapsed.value) return undefined
  return appendProcessSummaryHint(headerSummaryLine.value, t)
})

const headerSubtitleTooltip = computed(() =>
  appendProcessSummaryHint(headerDisplaySubtitle.value, t),
)

const headerAriaLabel = computed(() =>
  isCollapsed.value ? expandLabel.value : collapseLabel.value,
)

function onPanelHeaderClick() {
  userOverride.value = isCollapsed.value ? true : false
}

function distanceFromBottom(el: HTMLElement) {
  return el.scrollHeight - el.clientHeight - el.scrollTop
}

function handleProcessScroll() {
  const el = scrollRef.value
  if (!el) return
  const currentTop = el.scrollTop
  const delta = currentTop - lastKnownScrollTop
  lastKnownScrollTop = currentTop

  if (ProgrammaticScrollMark.isMarked(el, { threshold: unpinThreshold })) {
    return
  }

  if (delta < -userScrollMinDelta) {
    userScrollPinned.value = true
    return
  }

  // 向下滚（含自动贴底）不应触发 pin，否则会误升到 360px 并停止贴底
  if (delta > userScrollMinDelta) {
    return
  }

  if (distanceFromBottom(el) <= scrollBottomThreshold) {
    userScrollPinned.value = false
    return
  }

  if (Math.abs(delta) >= userScrollMinDelta) {
    userScrollPinned.value = true
  }
}

function handleProcessWheel(e: WheelEvent) {
  if (e.deltaY < -2) userScrollPinned.value = true
}

function handleProcessPointerDown(e: PointerEvent) {
  if (e.pointerType === "mouse" && e.button !== 0) return
  const el = scrollRef.value
  if (!el) return
  if (distanceFromBottom(el) > scrollBottomThreshold) {
    userScrollPinned.value = true
  }
}

function followProcessScroll() {
  if (!props.working || isCollapsed.value) return
  if (userScrollPinned.value) return
  const el = scrollRef.value
  if (!el) return
  const scrollHeight = el.scrollHeight
  if (
    scrollHeight <= lastFollowScrollHeight
    && ProgrammaticScrollMark.isAtBottom(el, scrollBottomThreshold)
  ) {
    return
  }
  lastFollowScrollHeight = scrollHeight
  ProgrammaticScrollMark.scrollToBottom(el, 2)
  lastKnownScrollTop = el.scrollTop
}

function scheduleFollowProcessScroll() {
  if (followScrollRaf !== undefined) return
  followScrollRaf = requestAnimationFrame(() => {
    followScrollRaf = undefined
    followProcessScroll()
  })
}

function observeScrollChildren(el: HTMLElement) {
  if (!resizeObserver) return
  for (const child of el.children) {
    if (child instanceof HTMLElement) resizeObserver.observe(child)
  }
}

function bindScrollObservers(el: HTMLElement | null) {
  resizeObserver?.disconnect()
  mutationObserver?.disconnect()
  if (!el) return

  resizeObserver = new ResizeObserver(() => {
    scheduleFollowProcessScroll()
  })
  observeScrollChildren(el)

  mutationObserver = new MutationObserver(() => {
    observeScrollChildren(el)
    scheduleFollowProcessScroll()
  })
  mutationObserver.observe(el, { childList: true, subtree: true, characterData: true })
}

function setScrollRef(el: unknown) {
  const node = (el as HTMLElement | null) ?? null
  scrollRef.value = node
  nextTick(() => {
    bindScrollObservers(node)
    scheduleFollowProcessScroll()
  })
}

watch(
  () => ({
    working: props.working,
    settled: props.processSettled,
    globalWorking: props.globalWorking,
    interactionDeliverablesBelow: props.interactionDeliverablesBelow,
  }),
  (next, prev) => {
    const panelState = { working: next.working, settled: next.settled }
    const prevPanelState = prev
      ? { working: prev.working, settled: prev.settled }
      : undefined
    const resolved = resolveProcessPanelExpanded(
      panelState,
      prevPanelState,
      autoExpandedPref.value,
      next.globalWorking,
      next.interactionDeliverablesBelow,
      prev?.globalWorking,
    )
    if (
      shouldClearUserOverrideForAutoCollapse(
        panelState,
        prevPanelState,
        resolved,
        next.globalWorking,
        prev?.globalWorking,
      )
    ) {
      userOverride.value = null
    }
    autoExpandedPref.value = resolved
    if (!next.working) {
      userExpandedViewport.value = false
      userScrollPinned.value = false
      lastFollowScrollHeight = 0
    }
  },
  { immediate: true },
)

watch(
  () => isCollapsed.value,
  (collapsed, prevCollapsed) => {
    if (collapsed && prevCollapsed === false) {
      const picked = pickCollapsedSummary()
      if (picked) collapsedSummaryPin.value = picked
      // 手动收起（userOverride=false）不跑自动收起动画，避免副标题 opacity 过渡闪灭
      if (userOverride.value !== false) {
        startAutoCollapseAnimation()
      }
    } else if (!collapsed) {
      collapsedSummaryPin.value = undefined
      isAutoCollapsing.value = false
      clearAutoCollapseTimer()
      nextTick(scheduleFollowProcessScroll)
    }
  },
)

watch(
  () => [props.working, isCollapsed.value, props.headerSubtitle, props.flatItems.length, isAwaitingContent.value] as const,
  () => nextTick(scheduleFollowProcessScroll),
)

watch(
  () => props.flatItems.map((item) => {
    const part = item.part as { text?: string; id?: string }
    return `${item.messageID}:${part.id ?? ""}:${part.text?.length ?? 0}`
  }).join("|"),
  () => nextTick(scheduleFollowProcessScroll),
)

watch(
  () => props.working && !isCollapsed.value,
  (active) => {
    if (followScrollTimer) {
      clearInterval(followScrollTimer)
      followScrollTimer = undefined
    }
    if (!active) {
      lastFollowScrollHeight = 0
    }
  },
  { immediate: true },
)

onUnmounted(() => {
  if (followScrollTimer) clearInterval(followScrollTimer)
  if (followScrollRaf !== undefined) cancelAnimationFrame(followScrollRaf)
  clearAutoCollapseTimer()
  resizeObserver?.disconnect()
  mutationObserver?.disconnect()
})
</script>
