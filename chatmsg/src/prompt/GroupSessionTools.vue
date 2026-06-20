<script setup lang="ts">
import { computed, inject, onBeforeUnmount, onMounted, ref, watch } from "vue"
import Icon from "../widget/icon/Icon.vue"
import PromptFooterHoverTip from "./PromptFooterHoverTip.vue"
import {
  fetchGroupDetail,
  fetchGroupSessionStatus,
  fetchGroupUserQueue,
  type GroupUserQueueItem,
} from "../session/SessionApi"
import { onGroupSessionSse } from "../session/groupSessionEvents"
import { speakerAvatarFallbackStyle } from "../session/speakerAvatarStyle"

const props = defineProps<{
  sessionId?: () => string | undefined
  workspaceDirectory: () => string
}>()

const emit = defineEmits<{
  selectMember: [payload: { seatId: string; displayName: string }]
  boundChange: [bound: boolean]
  membersChange: [members: Array<{ id: string; displayName: string }>]
}>()

const queueOpen = ref(false)
const membersOpen = ref(false)
const queueItems = ref<GroupUserQueueItem[]>([])
const groupMembers = ref<Array<{ id: string; role?: string }>>([])
const groupBound = ref(false)
const activeMember = ref<string | undefined>()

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

function onMemberChipClick(m: { id: string; role?: string }) {
  emit("selectMember", { seatId: m.id, displayName: memberDisplayName(m.id) })
}

async function refreshMembers() {
  const sessionId = sid.value
  const directory = dir.value
  if (!sessionId || !directory) {
    groupMembers.value = []
    groupBound.value = false
    activeMember.value = undefined
    emit("membersChange", [])
    return
  }
  const status = await fetchGroupSessionStatus(sessionId, directory)
  groupBound.value = Boolean(status?.bound)
  emit("boundChange", groupBound.value)
  activeMember.value = status?.activeMember as string | undefined
  if (!status?.bound) {
    groupMembers.value = []
    queueItems.value = []
    emit("membersChange", [])
    return
  }
  if (status.groupId) {
    const detail = await fetchGroupDetail(status.groupId, directory)
    groupMembers.value = detail?.members ?? []
    emit(
      "membersChange",
      groupMembers.value.map((m) => ({
        id: m.id,
        displayName: memberDisplayName(m.id),
      })),
    )
  } else {
    emit("membersChange", [])
  }
  await refreshQueue()
}

function applyMemberSse(properties: Record<string, unknown>) {
  if ("activeMember" in properties) {
    activeMember.value =
      typeof properties.activeMember === "string" && properties.activeMember
        ? properties.activeMember
        : undefined
  }
}

let unsubscribeSse: (() => void) | undefined

onMounted(() => {
  void refreshMembers()
  unsubscribeSse = onGroupSessionSse((payload) => {
    const eventSid = payload.properties?.sessionId
    if (sid.value && eventSid && eventSid !== sid.value) return
    if (payload.type === "group.user_queue") {
      void refreshQueue()
      return
    }
    applyMemberSse(payload.properties ?? {})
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
  <div v-if="groupBound" class="group-session-tools">
    <div v-if="membersOpen && groupMembers.length" class="group-members-bar">
      <button
        v-for="m in groupMembers"
        :key="m.id"
        type="button"
        class="group-member-chip group-member-chip--button"
        :class="{ 'group-member-chip--active': activeMember === m.id }"
        :title="m.role ? `${m.role} — 点击点名该席` : '点击点名该席'"
        @click="onMemberChipClick(m)"
      >
        <img
          v-if="memberAvatarUrl(m.id)"
          class="group-member-chip__avatar"
          :src="memberAvatarUrl(m.id)"
          :alt="memberDisplayName(m.id)"
        />
        <span
          v-else
          class="group-member-chip__avatar group-member-chip__avatar--fallback"
          :style="speakerAvatarFallbackStyle(m.id)"
        >
          {{ memberDisplayName(m.id).charAt(0) }}
        </span>
        <span class="group-member-chip__name">{{ memberDisplayName(m.id) }}</span>
      </button>
    </div>

    <div v-if="queueOpen && queueItems.length" class="group-user-queue-panel">
      <div class="group-user-queue-header">
        <span>用户消息队列</span>
        <span v-if="queueItems.length" class="group-queue-count">{{ queueItems.length }}</span>
      </div>
      <p class="group-user-queue-hint">会话运行中发送的消息会暂存于此，下次模型调用前注入提示词。</p>
      <ul v-if="queueItems.length" class="group-user-queue-list">
        <li v-for="item in queueItems" :key="item.id">{{ item.text }}</li>
      </ul>
      <p v-else class="group-user-queue-empty">暂无排队消息</p>
    </div>

    <Teleport to="#group-session-footer-icons">
      <div class="group-session-tool-icons">
        <PromptFooterHoverTip
          v-if="queueItems.length"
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
            <span v-if="queueItems.length" class="group-footer-icon-badge">{{ queueItems.length }}</span>
          </button>
        </PromptFooterHoverTip>
        <PromptFooterHoverTip
          title="组成员"
          description="查看当前群组全部成员及正在发言的成员"
          hint="点击展开/收起"
        >
          <button
            type="button"
            class="session-footer-icon-btn"
            :class="{ 'session-footer-icon-btn--active': membersOpen }"
            aria-label="组成员"
            :aria-pressed="membersOpen"
            @click="membersOpen = !membersOpen"
          >
            <Icon name="users" size="small" />
          </button>
        </PromptFooterHoverTip>
      </div>
    </Teleport>
  </div>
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

.group-members-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.group-member-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  padding: 2px 8px 2px 2px;
  border-radius: 999px;
  background: color-mix(in srgb, var(--w3-color-primary, #2f6bff) 10%, transparent);
  color: var(--text-base, #333);
  border: 0;
  cursor: pointer;
}

.group-member-chip--button:hover {
  background: color-mix(in srgb, var(--w3-color-primary, #2f6bff) 18%, transparent);
}

.group-member-chip__avatar {
  width: 22px;
  height: 22px;
  border-radius: 9999px;
  object-fit: cover;
  flex-shrink: 0;
}

.group-member-chip__avatar--fallback {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 11px;
  font-weight: 700;
}

.group-member-chip__name {
  max-width: 8rem;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.group-member-chip--active {
  background: color-mix(in srgb, var(--w3-color-primary, #2f6bff) 24%, transparent);
  font-weight: 600;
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

.group-user-queue-empty {
  margin: 0;
  opacity: 0.65;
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
