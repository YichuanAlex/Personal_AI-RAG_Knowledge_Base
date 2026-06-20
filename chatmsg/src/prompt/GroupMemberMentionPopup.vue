<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from "vue"
import type { InlinePopupSlotProps } from "./inline-trigger.types"
import { insertGroupMemberChip } from "./group-member-chip"

const props = defineProps<
  InlinePopupSlotProps & {
    members?: Array<{ id: string; displayName: string }>
  }
>()

const activeIndex = ref(0)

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

function pick(member: { id: string; displayName: string }) {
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
  props.inputApi.dismissInlineTrigger()
}

function onDocKeydown(e: KeyboardEvent) {
  if (!props.active || props.triggerId !== "group-member-mention") return
  const n = filtered.value.length
  if (n <= 0) return
  if (e.key === "ArrowDown") {
    e.preventDefault()
    activeIndex.value = (activeIndex.value + 1) % n
  } else if (e.key === "ArrowUp") {
    e.preventDefault()
    activeIndex.value = (activeIndex.value - 1 + n) % n
  } else if (e.key === "Enter" || e.key === "Tab") {
    e.preventDefault()
    pick(filtered.value[activeIndex.value] ?? filtered.value[0])
  } else if (e.key === "Escape") {
    props.inputApi.dismissInlineTrigger()
  }
}

watch(
  () => props.active && props.triggerId === "group-member-mention",
  (on) => {
    if (on) document.addEventListener("keydown", onDocKeydown, true)
    else document.removeEventListener("keydown", onDocKeydown, true)
  },
)

onBeforeUnmount(() => {
  document.removeEventListener("keydown", onDocKeydown, true)
})
</script>

<template>
  <Teleport v-if="active && triggerId === 'group-member-mention' && inputEl" to="body">
    <div
      class="group-member-mention-popup"
      data-chatmsg-inline-ui
      :style="{
        position: 'fixed',
        left: `${inputEl.getBoundingClientRect().left}px`,
        bottom: `${window.innerHeight - inputEl.getBoundingClientRect().top + 6}px`,
        minWidth: `${Math.max(inputEl.getBoundingClientRect().width, 200)}px`,
      }"
    >
      <div class="group-member-mention-popup__title">选择群组成员</div>
      <ul v-if="filtered.length" class="group-member-mention-popup__list">
        <li
          v-for="(m, i) in filtered"
          :key="m.id"
          class="group-member-mention-popup__item"
          :class="{ 'group-member-mention-popup__item--active': i === activeIndex }"
          @mousedown.prevent="pick(m)"
          @mouseenter="activeIndex = i"
        >
          <span class="group-member-mention-popup__name">{{ m.displayName }}</span>
          <span class="group-member-mention-popup__id">{{ m.id }}</span>
        </li>
      </ul>
      <p v-else class="group-member-mention-popup__empty">无匹配成员</p>
    </div>
  </Teleport>
</template>

<style scoped>
.group-member-mention-popup {
  z-index: 9999;
  max-height: 240px;
  overflow-y: auto;
  border-radius: 8px;
  border: 1px solid var(--border-weak, #e5e7eb);
  background: var(--surface-strong, #fff);
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.12);
  font-size: 13px;
}

.group-member-mention-popup__title {
  padding: 8px 12px 4px;
  font-weight: 600;
  color: var(--text-weak, #666);
}

.group-member-mention-popup__list {
  margin: 0;
  padding: 4px 0 8px;
  list-style: none;
}

.group-member-mention-popup__item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 6px 12px;
  cursor: pointer;
}

.group-member-mention-popup__item:hover,
.group-member-mention-popup__item--active {
  background: color-mix(in srgb, var(--w3-color-primary, #2f6bff) 10%, transparent);
}

.group-member-mention-popup__name {
  font-weight: 500;
}

.group-member-mention-popup__id {
  font-size: 11px;
  opacity: 0.65;
}

.group-member-mention-popup__empty {
  margin: 0;
  padding: 8px 12px 12px;
  opacity: 0.65;
}
</style>
