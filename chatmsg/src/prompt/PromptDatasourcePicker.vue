<script setup lang="ts">
import { computed, ref, unref, watch } from "vue"
import {
  fetchSessionDatasources,
  patchSessionDatasource,
  type SessionDatasourceItem,
} from "../session/SessionApi"
import Icon from "../widget/icon/Icon.vue"
import { calcSessionDropdownStyle } from "./calcSessionDropdownStyle"

const props = defineProps<{
  sessionId?: string
  directory: () => string
  agentName?: string
  selectedName?: string
  emptyText: string
  onSelect?: (name: string) => void
}>()

const items = ref<SessionDatasourceItem[]>([])
const loading = ref(false)
const open = ref(false)
const triggerRef = ref<HTMLElement | null>(null)
const dropdownStyle = ref<Record<string, string>>({})

const display = computed(() => {
  const selected = props.selectedName?.trim()
  if (selected) return selected
  const first = items.value[0]?.name
  return first ?? props.emptyText
})

const visible = computed(() => items.value.length > 0)

async function refresh() {
  const sid = props.sessionId?.trim()
  const dir = props.directory()?.trim()
  if (!sid || !dir) {
    items.value = []
    return
  }
  loading.value = true
  try {
    const res = await fetchSessionDatasources(sid, dir, props.agentName)
    items.value = res?.items ?? []
    const selected = res?.selected?.trim()
    if (selected && selected !== props.selectedName?.trim()) {
      props.onSelect?.(selected)
    }
  } catch {
    items.value = []
  } finally {
    loading.value = false
  }
}

function toggle() {
  if (!visible.value || loading.value) return
  open.value = !open.value
  if (open.value && triggerRef.value) {
    dropdownStyle.value = calcSessionDropdownStyle(triggerRef.value, 160)
  }
}

async function select(name: string) {
  const sid = props.sessionId?.trim()
  const dir = props.directory()?.trim()
  if (!sid || !dir) return
  try {
    const res = await patchSessionDatasource(sid, dir, name, props.agentName)
    items.value = res.items ?? []
    props.onSelect?.(res.selected ?? name)
  } catch {
    props.onSelect?.(name)
  } finally {
    open.value = false
  }
}

watch(
  () => [props.sessionId, props.directory(), props.agentName] as const,
  () => { void refresh() },
  { immediate: true },
)
</script>

<template>
  <button
    v-if="visible"
    ref="triggerRef"
    type="button"
    class="session-meta-btn session-meta-btn--dropdown"
    :disabled="loading"
    @click.stop="toggle()"
  >
    <span class="session-meta-label">{{ display }}</span>
    <Icon name="chevron-down" size="small" class="session-meta-chevron" />
  </button>
  <Teleport to="body">
    <div
      v-if="open"
      class="session-dropdown-menu prompt-datasource-menu"
      :style="unref(dropdownStyle)"
    >
      <button
        v-for="item in items"
        :key="item.name"
        type="button"
        class="session-dropdown-item"
        @click.stop="select(item.name)"
      >
        <span class="prompt-datasource-name">{{ item.name }}</span>
        <span v-if="item.purpose" class="prompt-datasource-purpose">{{ item.purpose }}</span>
      </button>
    </div>
  </Teleport>
</template>

<style scoped>
.prompt-datasource-menu {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 4px;
}
.prompt-datasource-name {
  display: block;
  font-weight: 600;
}
.prompt-datasource-purpose {
  display: block;
  font-size: 12px;
  opacity: 0.75;
}
</style>
