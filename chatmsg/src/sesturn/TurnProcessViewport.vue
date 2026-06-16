<template>
  <div
    v-if="shouldShowViewport"
    data-component="turn-process-viewport"
    :data-collapsed="isCollapsed ? '' : undefined"
    :data-expanded="!isCollapsed ? '' : undefined"
    :data-working="working ? '' : undefined"
    :data-user-pinned="userPinnedScroll ? '' : undefined"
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
        :title="isCollapsed ? summaryLine : undefined"
        @click.stop="onPanelHeaderClick"
      >
        <span data-slot="turn-process-panel-header-leading" aria-hidden="true">
          <span
            v-if="showHeaderErrorIcon"
            data-slot="turn-process-panel-header-icon"
            data-tone="error"
          >
            <Icon name="circle-x" size="small" />
          </span>
          <span v-else-if="headerDotState === 'done'" data-slot="turn-process-panel-header-icon">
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
              :title="headerDisplaySubtitle"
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
            >
              <slot />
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
import { buildProcessCollapsedSummary } from "./turnActivitySummary"
import type { ProcessHeaderPhase } from "./turnProcessHeader"
import { hasDurableProcessParts } from "./turnProcessArchive"
import { resolveProcessPanelExpanded, resolveProcessPanelCollapsed, shouldClearUserOverrideForAutoCollapse, type ProcessPanelUserOverride } from "./turnProcessViewportState"
import { turnProcessPanelExpandedKey, turnProcessPinScrollKey } from "./turnProcessViewportContext"
import type { ProcessPartErrorMap } from "./turnProcessPartErrorContext"
import { turnProcessPartErrorKey } from "./turnProcessPartErrorContext"

const props = defineProps<{
  working: boolean
  /** 本 turn 是否仍在流式输出（用于禁止过程条在步骤切换时自动收起） */
  globalWorking?: boolean
  /** 下方已有 ask/A2UI 常显区：流式中也允许收起 */
  interactionDeliverablesBelow?: boolean
  processSettled: boolean
  hasContent: boolean
  flatItems: { messageID: string; message: AssistantMessage; part: PartType }[]
  assistantMessages: AssistantMessage[]
  seedPartErrors?: ProcessPartErrorMap
  headerPhase?: ProcessHeaderPhase
  headerSubtitle?: string
  headerDotActive?: boolean
  showHeaderSubtitleShimmer?: boolean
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
const showHeaderErrorIcon = computed(() => hasProcessErrors.value && !props.working)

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
const userPinnedScroll = ref(false)
const scrollRef = ref<HTMLElement | null>(null)

function pinProcessScroll() {
  userPinnedScroll.value = true
}

provide(turnProcessPinScrollKey, pinProcessScroll)

const scrollBottomThreshold = 24
/** 取消 pin 的迟滞阈值：比 pin 阈值更宽松，防止在边界附近反复振荡 */
const unpinThreshold = 48
/** 检测用户真实滚动的最小 scrollTop 变化量（px），低于此值视为布局变化引起的被动滚动 */
const userScrollMinDelta = 3

let resizeObserver: ResizeObserver | undefined
let mutationObserver: MutationObserver | undefined
let followScrollTimer: ReturnType<typeof setInterval> | undefined
let lastKnownScrollTop = 0
let lastProgrammaticScrollTime = 0

const AUTO_COLLAPSE_MS = 480
const isAutoCollapsing = ref(false)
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
const isAwaitingContent = computed(() => props.working && !props.hasContent)

const summaryLine = computed(() =>
  buildProcessCollapsedSummary(props.flatItems, props.assistantMessages, t),
)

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
  // 自动收起动画期间保持流式副标题，避免与高度动画叠加产生「文案跳变」
  if (isCollapsed.value && isAutoCollapsing.value) {
    return props.headerSubtitle || summaryLine.value || undefined
  }
  if (isCollapsed.value) {
    if (props.working) return props.headerSubtitle
    return summaryLine.value || props.headerSubtitle || undefined
  }
  return props.headerSubtitle
})

const showHeaderSubtitleShimmer = computed(() => Boolean(props.showHeaderSubtitleShimmer))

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
  const delta = Math.abs(currentTop - lastKnownScrollTop)
  lastKnownScrollTop = currentTop

  if (distanceFromBottom(el) <= scrollBottomThreshold) {
    userPinnedScroll.value = false
    return
  }

  if (ProgrammaticScrollMark.isMarked(el, { threshold: unpinThreshold })) {
    return
  }

  const sinceProgrammatic = Date.now() - lastProgrammaticScrollTime
  if (sinceProgrammatic < 200 && delta < userScrollMinDelta) {
    return
  }

  userPinnedScroll.value = true
}

function handleProcessWheel(e: WheelEvent) {
  if (e.deltaY < -2) userPinnedScroll.value = true
}

function followProcessScroll() {
  if (!props.working || isCollapsed.value) return
  if (userPinnedScroll.value) return
  const el = scrollRef.value
  if (!el) return
  lastProgrammaticScrollTime = Date.now()
  ProgrammaticScrollMark.scrollToBottom(el)
  lastKnownScrollTop = el.scrollTop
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
    requestAnimationFrame(followProcessScroll)
  })
  resizeObserver.observe(el)
  observeScrollChildren(el)

  mutationObserver = new MutationObserver(() => {
    observeScrollChildren(el)
    requestAnimationFrame(followProcessScroll)
  })
  mutationObserver.observe(el, { childList: true, subtree: true, characterData: true })
}

function setScrollRef(el: unknown) {
  const node = (el as HTMLElement | null) ?? null
  scrollRef.value = node
  nextTick(() => {
    bindScrollObservers(node)
    followProcessScroll()
  })
}

watch(
  () => ({
    working: props.working,
    settled: props.processSettled,
  }),
  (next, prev) => {
    const resolved = resolveProcessPanelExpanded(
      next,
      prev,
      autoExpandedPref.value,
      props.globalWorking,
      props.interactionDeliverablesBelow,
    )
    if (shouldClearUserOverrideForAutoCollapse(next, prev, resolved)) {
      userOverride.value = null
    }
    autoExpandedPref.value = resolved
    if (!next.working) userPinnedScroll.value = false
  },
  { immediate: true },
)

watch(
  () => isCollapsed.value,
  (collapsed, prevCollapsed) => {
    if (collapsed && prevCollapsed === false) {
      if (userOverride.value !== false) startAutoCollapseAnimation()
    } else if (!collapsed) {
      isAutoCollapsing.value = false
      clearAutoCollapseTimer()
      nextTick(followProcessScroll)
    }
  },
)

watch(
  () => [props.working, isCollapsed.value, props.headerSubtitle, props.flatItems.length] as const,
  () => nextTick(followProcessScroll),
)

watch(
  () => props.flatItems.map((item) => {
    const part = item.part as { text?: string; id?: string }
    return `${item.messageID}:${part.id ?? ""}:${part.text?.length ?? 0}`
  }).join("|"),
  () => nextTick(followProcessScroll),
)

watch(
  () => props.working && !isCollapsed.value,
  (active) => {
    if (followScrollTimer) {
      clearInterval(followScrollTimer)
      followScrollTimer = undefined
    }
    if (!active) return
    followScrollTimer = setInterval(followProcessScroll, 100)
  },
  { immediate: true },
)

onUnmounted(() => {
  if (followScrollTimer) clearInterval(followScrollTimer)
  clearAutoCollapseTimer()
  resizeObserver?.disconnect()
  mutationObserver?.disconnect()
})
</script>
