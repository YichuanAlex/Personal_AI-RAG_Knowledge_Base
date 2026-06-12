<template>
  <div
    v-if="hasContent || working"
    data-component="turn-process-viewport"
    :data-collapsed="isCollapsed ? '' : undefined"
    :data-expanded="!isCollapsed ? '' : undefined"
    :data-working="working ? '' : undefined"
    :data-user-pinned="userPinnedScroll ? '' : undefined"
    :data-awaiting-content="isAwaitingContent ? '' : undefined"
    :data-header-phase="headerPhase !== 'settled' ? headerPhase : undefined"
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
        :aria-expanded="!isCollapsed && hasContent"
        :aria-label="headerAriaLabel"
        :title="isCollapsed ? summaryLine : undefined"
        :disabled="!isCollapsed && isAwaitingContent ? true : undefined"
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
              :title="headerDisplaySubtitle"
            >{{ headerDisplaySubtitle }}</span>
          </template>
        </span>
        <span data-slot="turn-process-panel-header-chevron" aria-hidden="true">
          <Icon name="chevron-down" size="small" />
        </span>
      </button>

      <div
        v-if="hasContent"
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
import { resolveProcessPanelExpanded } from "./turnProcessViewportState"
import { turnProcessPinScrollKey } from "./turnProcessViewportContext"

const props = defineProps<{
  working: boolean
  processSettled: boolean
  hasContent: boolean
  flatItems: { messageID: string; message: AssistantMessage; part: PartType }[]
  assistantMessages: AssistantMessage[]
  headerPhase?: ProcessHeaderPhase
  headerSubtitle?: string
  headerDotActive?: boolean
  showHeaderSubtitleShimmer?: boolean
}>()

const lang = useLanguage()
const t = (k: string, params?: Record<string, string | number>) => lang.t(k, params)

const userExpanded = ref(false)
const userPinnedScroll = ref(false)
const scrollRef = ref<HTMLElement | null>(null)

function pinProcessScroll() {
  userPinnedScroll.value = true
}

provide(turnProcessPinScrollKey, pinProcessScroll)
const scrollBottomThreshold = 24

let resizeObserver: ResizeObserver | undefined
let mutationObserver: MutationObserver | undefined
let followScrollTimer: ReturnType<typeof setInterval> | undefined

/** 流式进行中不收起，避免过渡语只在摘要条外可见 */
const canCollapse = computed(() => props.processSettled && !props.working)
const isCollapsed = computed(() => canCollapse.value && !userExpanded.value)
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
  if (isCollapsed.value) {
    if (props.working) return props.headerSubtitle
    return summaryLine.value || props.headerSubtitle || undefined
  }
  return props.headerSubtitle
})

const showHeaderSubtitleShimmer = computed(() => Boolean(props.showHeaderSubtitleShimmer))

const headerAriaLabel = computed(() => {
  if (isCollapsed.value) return expandLabel.value
  if (canCollapse.value) return collapseLabel.value
  return undefined
})

function onPanelHeaderClick() {
  if (isCollapsed.value) {
    userExpanded.value = true
    return
  }
  if (canCollapse.value) userExpanded.value = false
}

function distanceFromBottom(el: HTMLElement) {
  return el.scrollHeight - el.clientHeight - el.scrollTop
}

function handleProcessScroll() {
  const el = scrollRef.value
  if (!el) return
  if (distanceFromBottom(el) <= scrollBottomThreshold) {
    userPinnedScroll.value = false
    return
  }
  if (!ProgrammaticScrollMark.isMarked(el, { threshold: scrollBottomThreshold })) {
    userPinnedScroll.value = true
  }
}

function handleProcessWheel(e: WheelEvent) {
  if (e.deltaY < 0) userPinnedScroll.value = true
}

function followProcessScroll() {
  if (!props.working || isCollapsed.value) return
  if (userPinnedScroll.value) return
  const el = scrollRef.value
  if (!el) return
  ProgrammaticScrollMark.scrollToBottom(el)
  ProgrammaticScrollMark.pinParentIfNearBottom(el, 96)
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
    userExpanded.value = resolveProcessPanelExpanded(next, prev, userExpanded.value)
    if (!next.working) userPinnedScroll.value = false
  },
  { immediate: true },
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
  resizeObserver?.disconnect()
  mutationObserver?.disconnect()
})
</script>
