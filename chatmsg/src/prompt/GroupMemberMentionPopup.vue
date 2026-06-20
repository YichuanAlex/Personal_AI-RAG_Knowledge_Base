<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from "vue"
import type { InlinePopupSlotProps } from "./inline-trigger.types"
import { insertGroupMemberChip } from "./group-member-chip"
import { speakerAvatarFallbackStyle } from "../session/speakerAvatarStyle"
import {
  caretRectToAnchor,
  getComposerCaretRect,
  layoutMentionPopupAboveCaret,
  type CaretAnchorPoint,
} from "./composerCaretGeometry"

export type GroupMemberMentionOption = {
  id: string
  displayName: string
  avatarUrl?: string
}

const props = defineProps<
  InlinePopupSlotProps & {
    members?: GroupMemberMentionOption[]
  }
>()

const activeIndex = ref(0)
const popupScrollRef = ref<HTMLElement | null>(null)
const showScrollbar = ref(false)
let scrollHideTimer = 0

function revealScrollbar() {
  showScrollbar.value = true
  clearTimeout(scrollHideTimer)
  scrollHideTimer = window.setTimeout(() => {
    showScrollbar.value = false
  }, 900)
}

function onPopupScroll() {
  revealScrollbar()
}

const members = computed(() => props.members ?? [])

const filtered = computed(() => {
  const q = (props.triggerContext?.query ?? "").trim().toLowerCase()
  if (!q) return members.value
  return members.value.filter(
    (m) =>
      m.displayName.toLowerCase().includes(q) ||
      m.id.toLowerCase().includes(q),
  )
})

watch(
  () => [props.active, filtered.value.length] as const,
  () => {
    activeIndex.value = 0
  },
)

function pick(member: GroupMemberMentionOption) {
  const ctx = props.triggerContext
  if (!ctx || ctx.triggerId !== "group-member-mention") return
  if (!props.inputEl) return
  insertGroupMemberChip(
    props.inputEl,
    props.inputApi,
    ctx.triggerRange.start,
    member.id,
    member.displayName,
  )
  // 延迟关闭，避免 Enter 冒泡到输入框时被误判为「发送」
  void nextTick(() => props.inputApi.dismissInlineTrigger())
}

function consumeKey(e: KeyboardEvent) {
  e.preventDefault()
  e.stopPropagation()
}

function onDocKeydown(e: KeyboardEvent) {
  if (!props.active || props.triggerId !== "group-member-mention") return
  const n = filtered.value.length
  if (e.key === "ArrowDown" && n > 0) {
    consumeKey(e)
    activeIndex.value = (activeIndex.value + 1) % n
    revealScrollbar()
  } else if (e.key === "ArrowUp" && n > 0) {
    consumeKey(e)
    activeIndex.value = (activeIndex.value - 1 + n) % n
    revealScrollbar()
  } else if (e.key === "Enter" || e.key === "Tab") {
    consumeKey(e)
    if (n > 0) pick(filtered.value[activeIndex.value] ?? filtered.value[0])
  } else if (e.key === "Escape") {
    consumeKey(e)
    props.inputApi.dismissInlineTrigger()
  }
}

watch(
  () => props.active && props.triggerId === "group-member-mention",
  (on) => {
    if (on) document.addEventListener("keydown", onDocKeydown, true)
    else {
      document.removeEventListener("keydown", onDocKeydown, true)
      showScrollbar.value = false
      clearTimeout(scrollHideTimer)
    }
  },
)

function memberInitial(name: string): string {
  const t = name.trim()
  return t ? t.charAt(0) : "?"
}

const caretAnchor = ref<CaretAnchorPoint | null>(null)
let repositionRaf = 0
let scrollInputEl: HTMLDivElement | null = null

function updateCaretAnchor() {
  const el = props.inputEl
  if (!el || !props.active || props.triggerId !== "group-member-mention") {
    caretAnchor.value = null
    return
  }
  const rect = getComposerCaretRect(el, props.triggerContext?.caretOffset)
  caretAnchor.value = rect ? caretRectToAnchor(rect) : null
}

function scheduleCaretAnchorUpdate() {
  cancelAnimationFrame(repositionRaf)
  repositionRaf = requestAnimationFrame(updateCaretAnchor)
}

watch(
  () =>
    [
      props.active,
      props.triggerId,
      props.triggerContext?.caretOffset,
      props.triggerContext?.query,
      props.inputEl,
    ] as const,
  () => {
    if (props.active && props.triggerId === "group-member-mention") {
      scheduleCaretAnchorUpdate()
    }
  },
  { immediate: true },
)

watch(
  () => props.active && props.triggerId === "group-member-mention",
  (on) => {
    if (on) {
      scrollInputEl = props.inputEl
      window.addEventListener("scroll", scheduleCaretAnchorUpdate, true)
      window.addEventListener("resize", scheduleCaretAnchorUpdate)
      document.addEventListener("selectionchange", scheduleCaretAnchorUpdate)
      scrollInputEl?.addEventListener("scroll", scheduleCaretAnchorUpdate)
      scrollInputEl?.addEventListener("input", scheduleCaretAnchorUpdate)
      void nextTick(updateCaretAnchor)
    } else {
      window.removeEventListener("scroll", scheduleCaretAnchorUpdate, true)
      window.removeEventListener("resize", scheduleCaretAnchorUpdate)
      document.removeEventListener("selectionchange", scheduleCaretAnchorUpdate)
      scrollInputEl?.removeEventListener("scroll", scheduleCaretAnchorUpdate)
      scrollInputEl?.removeEventListener("input", scheduleCaretAnchorUpdate)
      scrollInputEl = null
      caretAnchor.value = null
    }
  },
)

onBeforeUnmount(() => {
  document.removeEventListener("keydown", onDocKeydown, true)
  cancelAnimationFrame(repositionRaf)
  clearTimeout(scrollHideTimer)
  window.removeEventListener("scroll", scheduleCaretAnchorUpdate, true)
  window.removeEventListener("resize", scheduleCaretAnchorUpdate)
  document.removeEventListener("selectionchange", scheduleCaretAnchorUpdate)
  scrollInputEl?.removeEventListener("scroll", scheduleCaretAnchorUpdate)
  scrollInputEl?.removeEventListener("input", scheduleCaretAnchorUpdate)
})

const popupLayout = computed(() => {
  const anchor = caretAnchor.value
  if (!anchor) {
    return { popup: { display: "none" }, beak: {} }
  }
  return layoutMentionPopupAboveCaret(anchor)
})

const popupStyle = computed(() => popupLayout.value.popup)
const beakStyle = computed(() => popupLayout.value.beak)

watch(activeIndex, () => {
  void nextTick(() => {
    popupScrollRef.value
      ?.querySelector<HTMLElement>(".group-member-mention-popup__item--active")
      ?.scrollIntoView({ block: "nearest" })
  })
})
</script>

<template>
  <Teleport v-if="active && triggerId === 'group-member-mention' && inputEl" to="body">
    <div
      ref="popupScrollRef"
      class="group-member-mention-popup"
      :class="{ 'group-member-mention-popup--scrolling': showScrollbar }"
      data-chatmsg-inline-ui
      :style="popupStyle"
      @scroll="onPopupScroll"
      @wheel="revealScrollbar"
    >
      <ul v-if="filtered.length" class="group-member-mention-popup__list">
        <li
          v-for="(m, i) in filtered"
          :key="m.id"
          class="group-member-mention-popup__item"
          :class="{ 'group-member-mention-popup__item--active': i === activeIndex }"
          @mousedown.prevent="pick(m)"
          @mouseenter="activeIndex = i"
        >
          <span class="group-member-mention-popup__avatar-wrap">
            <img
              v-if="m.avatarUrl"
              class="group-member-mention-popup__avatar"
              :src="m.avatarUrl"
              :alt="m.displayName"
            />
            <span
              v-else
              class="group-member-mention-popup__avatar group-member-mention-popup__avatar--fallback"
              :style="speakerAvatarFallbackStyle(m.id)"
            >
              {{ memberInitial(m.displayName) }}
            </span>
          </span>
          <span class="group-member-mention-popup__name">{{ m.displayName }}</span>
        </li>
      </ul>
      <p v-else class="group-member-mention-popup__empty">无匹配成员</p>
      <span class="group-member-mention-popup__beak" aria-hidden="true" :style="beakStyle" />
    </div>
  </Teleport>
</template>

<style scoped>
.group-member-mention-popup {
  z-index: 9999;
  max-height: 240px;
  overflow-y: auto;
  border-radius: 8px;
  background: #fff;
  box-shadow: 0 2px 12px rgba(0, 0, 0, 0.12);
  font-size: 16px;
  position: relative;
  -webkit-overflow-scrolling: touch;
  scrollbar-width: none;
  -ms-overflow-style: none;
}

.group-member-mention-popup::-webkit-scrollbar {
  width: 0;
  height: 0;
}

.group-member-mention-popup--scrolling {
  scrollbar-width: thin;
  scrollbar-color: rgba(0, 0, 0, 0.22) transparent;
}

.group-member-mention-popup--scrolling::-webkit-scrollbar {
  width: 4px;
}

.group-member-mention-popup--scrolling::-webkit-scrollbar-track {
  background: transparent;
}

.group-member-mention-popup--scrolling::-webkit-scrollbar-thumb {
  background: rgba(0, 0, 0, 0.22);
  border-radius: 999px;
}

.group-member-mention-popup--scrolling::-webkit-scrollbar-thumb:hover {
  background: rgba(0, 0, 0, 0.32);
}

.group-member-mention-popup__list {
  margin: 0;
  padding: 4px 0;
  list-style: none;
}

.group-member-mention-popup__item {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 16px;
  cursor: pointer;
  transition: background 0.12s ease;
}

.group-member-mention-popup__item:hover,
.group-member-mention-popup__item--active {
  background: #ececec;
}

.group-member-mention-popup__avatar-wrap {
  flex-shrink: 0;
}

.group-member-mention-popup__avatar {
  width: 40px;
  height: 40px;
  border-radius: 4px;
  object-fit: cover;
  display: block;
}

.group-member-mention-popup__avatar--fallback {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 16px;
  font-weight: 600;
  color: #fff;
}

.group-member-mention-popup__name {
  min-width: 0;
  flex: 1;
  font-weight: 400;
  color: #111;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.group-member-mention-popup__empty {
  margin: 0;
  padding: 16px;
  color: #999;
  font-size: 14px;
  text-align: center;
}

.group-member-mention-popup__beak {
  position: absolute;
  bottom: -5px;
  width: 10px;
  height: 10px;
  background: #fff;
  box-shadow: 2px 2px 4px rgba(0, 0, 0, 0.06);
  transform: rotate(45deg);
  pointer-events: none;
}
</style>
