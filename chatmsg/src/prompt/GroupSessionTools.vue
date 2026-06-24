<script setup lang="ts">
import { computed, inject, onBeforeUnmount, onMounted, ref, watch } from "vue"
import Icon from "../widget/icon/Icon.vue"
import PromptFooterHoverTip from "./PromptFooterHoverTip.vue"
import {
  fetchGroupDetail,
  fetchGroupSessionStatus,
  fetchGroupUserQueue,
  resolveBoundGroupId,
  type GroupUserQueueItem,
} from "../session/SessionApi"
import { onGroupSessionSse } from "../session/groupSessionEvents"

const props = defineProps<{
  sessionId?: () => string | undefined
  workspaceDirectory: () => string
}>()

const emit = defineEmits<{
  boundChange: [bound: boolean]
  membersChange: [members: Array<{ id: string; displayName: string; avatarUrl?: string }>]
  coordinatorChange: [coordinator: string | undefined]
}>()

const queueOpen = ref(false)
const queueItems = ref<GroupUserQueueItem[]>([])
const groupMembers = ref<Array<{ id: string; role?: string }>>([])
const groupBound = ref(false)

const sid = computed(() => props.sessionId?.() ?? "")
const dir = computed(() => props.workspaceDirectory() ?? "")

const resolveAgentInfo = inject<(rawName: string) => { displayName: string; avatarUrl?: string } | null>(
  "agentInfoResolver",
  () => null,
)

function memberDisplayName(id: string): string {
  return resolveAgentInfo?.(id)?.displayName ?? id
}

function memberAvatarUrl(id: string): string | undefined {
  return resolveAgentInfo?.(id)?.avatarUrl
}

async function refreshQueue() {
  const sessionId = sid.value
  const directory = dir.value
  if (!sessionId || !directory || !groupBound.value) {
    queueItems.value = []
    return
  }
  const q = await fetchGroupUserQueue(sessionId, directory)
  queueItems.value = q.items
}

async function refreshMembers() {
  const sessionId = sid.value
  const directory = dir.value
  if (!sessionId || !directory) {
    groupMembers.value = []
    groupBound.value = false
    emit("membersChange", [])
    emit("boundChange", false)
    emit("coordinatorChange", undefined)
    return
  }
  const status = await fetchGroupSessionStatus(sessionId, directory)
  const boundGroupId = resolveBoundGroupId(status)
  groupBound.value = Boolean(status?.bound && boundGroupId)
  emit("boundChange", groupBound.value)
  if (!status?.bound || !boundGroupId) {
    groupMembers.value = []
    queueItems.value = []
    emit("membersChange", [])
    emit("coordinatorChange", undefined)
    return
  }
  let coordinator: string | undefined
  if (boundGroupId) {
    const detail = await fetchGroupDetail(boundGroupId, directory)
    groupMembers.value = detail?.members ?? []
    coordinator = detail?.coordinator ?? status.group?.coordinator
    emit(
      "membersChange",
      groupMembers.value.map((m) => ({
        id: m.id,
        displayName: memberDisplayName(m.id),
        avatarUrl: memberAvatarUrl(m.id),
      })),
    )
  } else {
    coordinator = status.group?.coordinator
    emit("membersChange", [])
  }
  emit("coordinatorChange", coordinator)
  await refreshQueue()
}

let unsubscribeSse: (() => void) | undefined

onMounted(() => {
  void refreshMembers()
  unsubscribeSse = onGroupSessionSse((payload) => {
    const eventSid = payload.properties?.sessionId
    if (sid.value && eventSid && eventSid !== sid.value) return
    if (payload.type === "group.user_queue") {
      void refreshQueue()
    }
  })
})
onBeforeUnmount(() => unsubscribeSse?.())
watch([sid, dir], () => void refreshMembers())
watch(queueItems, (items) => {
  if (!items.length) queueOpen.value = false
})

defineExpose({ refresh: refreshMembers })
</script>

<template>
  <template v-if="groupBound && queueItems.length">
    <div v-if="queueOpen" class="group-session-tools">
      <div class="group-user-queue-panel">
        <div class="group-user-queue-header">
          <span>用户消息队列</span>
          <span class="group-queue-count">{{ queueItems.length }}</span>
        </div>
        <p class="group-user-queue-hint">会话运行中发送的消息会暂存于此，下次模型调用前注入提示词。</p>
        <ul class="group-user-queue-list">
          <li v-for="item in queueItems" :key="item.id">{{ item.text }}</li>
        </ul>
      </div>
    </div>

    <Teleport to="#group-session-footer-icons">
      <div class="group-session-tool-icons">
        <PromptFooterHoverTip
          title="用户消息队列"
          description="查看运行中暂存的用户消息，将在下次模型调用前注入"
          hint="点击展开/收起"
        >
          <button
            type="button"
            class="session-footer-icon-btn"
            :class="{ 'session-footer-icon-btn--active': queueOpen }"
            aria-label="用户消息队列"
            :aria-pressed="queueOpen"
            @click="queueOpen = !queueOpen"
          >
            <Icon name="checklist" size="small" />
            <span class="group-footer-icon-badge">{{ queueItems.length }}</span>
          </button>
        </PromptFooterHoverTip>
      </div>
    </Teleport>
  </template>
</template>

<style scoped>
.group-session-tools {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 8px 12px 0;
}

.group-session-tool-icons {
  display: flex;
  align-items: center;
  gap: 4px;
}

.group-footer-icon-badge {
  position: absolute;
  top: 2px;
  right: 0;
  min-width: 14px;
  height: 14px;
  padding: 0 3px;
  border-radius: 999px;
  background: var(--w3-color-primary, #2f6bff);
  color: #fff;
  font-size: 9px;
  font-weight: 600;
  line-height: 14px;
  text-align: center;
  pointer-events: none;
}

.group-user-queue-panel {
  padding: 8px 10px;
  border-radius: 8px;
  border: 1px solid color-mix(in srgb, var(--border-weak, #e5e7eb) 80%, transparent);
  background: color-mix(in srgb, var(--surface-strong, #fff) 92%, var(--background-base) 8%);
  font-size: 12px;
}

.group-user-queue-header {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  font-weight: 600;
  margin-bottom: 4px;
}

.group-user-queue-hint {
  margin: 0 0 6px;
  opacity: 0.72;
  line-height: 1.45;
}

.group-queue-count {
  margin-left: auto;
  min-width: 18px;
  text-align: center;
  border-radius: 999px;
  background: var(--w3-color-primary, #2f6bff);
  color: #fff;
  font-size: 11px;
  line-height: 18px;
}

.group-user-queue-list {
  margin: 0;
  padding-left: 18px;
  max-height: 96px;
  overflow-y: auto;
}

.session-footer-icon-btn {
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 28px;
  border: 0;
  border-radius: 6px;
  background: transparent;
  color: var(--text-base, #333);
  --icon-base: var(--text-base, #333);
  cursor: pointer;
  padding: 0;
  transition: background 0.15s, color 0.15s;
}

.session-footer-icon-btn:hover {
  background: var(--background-weaker-base, rgba(0, 0, 0, 0.04));
  color: var(--text-strong, #111);
  --icon-base: var(--text-strong, #111);
}

.session-footer-icon-btn--active {
  background: color-mix(in srgb, var(--w3-color-primary, #2d5afa) 12%, transparent);
  color: var(--w3-color-primary, var(--syntax-type, #2d5afa));
  --icon-base: var(--w3-color-primary, var(--syntax-type, #2d5afa));
}
</style>
