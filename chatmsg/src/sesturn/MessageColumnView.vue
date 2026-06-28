<template>
  <div v-if="!syntheticUserTurn && attachmentParts.length" data-slot="session-turn-attachments" aria-live="off">
    <MessageView :message="userMessage" :parts="attachmentParts" />
  </div>
  <div v-if="!syntheticUserTurn" data-slot="session-turn-sticky" :ref="(el) => setStickyRef(el as HTMLDivElement | undefined)">
    <div
      v-if="variant === 'chat'"
      data-slot="session-turn-user-row"
      class="flex items-start gap-2"
    >
      <div data-slot="session-turn-message-content" aria-live="off">
        <MessageView :message="userMessage" :parts="stickyParts" />
      </div>
      <img
        v-if="resolvedUserAvatar"
        data-slot="session-turn-avatar"
        :src="resolvedUserAvatar"
        :alt="userName ?? ''"
        class="h-10 w-10 rounded-full"
      />
    </div>
    <div v-else data-slot="session-turn-message-content" aria-live="off">
      <MessageView :message="userMessage" :parts="stickyParts" />
    </div>
  </div>
  <!-- 待办执行过渡语：synthetic turn 隐藏用户气泡后，用一条简洁行标识执行启动 -->
  <div
    v-if="syntheticUserTurn && todoTransitionText"
    class="todo-transition-line"
    :class="{
      'todo-transition-line--active': todoTransitionActive,
      'todo-transition-line--completed': todoTransitionCompleted,
    }"
  >
    <span class="todo-transition-line__icon">{{ transitionIcon }}</span>
    <span class="todo-transition-line__text">{{ todoTransitionText }}</span>
  </div>
  <!-- 群组接力 / 普通 turn：发言者头像与名称（synthetic 成员轮次也须展示） -->
  <div
    v-if="variant === 'chat' && showBotSpeakerHeader"
    data-slot="session-turn-bot-header"
    class="mt-2 flex items-center gap-2"
  >
    <img
      v-if="displayedBotAvatar"
      data-slot="session-turn-avatar"
      :src="displayedBotAvatar"
      :alt="resolvedBotName"
      class="h-10 w-10 rounded-full object-cover"
      @error="onBotAvatarError"
    />
    <span
      v-else-if="turnSpeakerAgent"
      data-slot="session-turn-avatar"
      class="inline-flex h-10 w-10 shrink-0 items-center justify-center rounded-full text-sm font-semibold text-white"
      :style="speakerAvatarFallbackStyle(fallbackSeatId)"
    >
      {{ resolvedBotName.charAt(0) }}
    </span>
    <span v-if="resolvedBotName" data-slot="session-turn-bot-name">{{ resolvedBotName }}</span>
  </div>
</template>

<script setup lang="ts">
import { computed, inject, ref, watch } from "vue"
import { FilePart, type Part as PartType, type UserMessage } from "../shared/sdk/client"
import { Message } from "../msgpart/message/Message"
import type { I18nLike } from "../shared/types/i18n"
import botAvatarUrl from "../widget/assets/机器人.svg"
import maleAvatarUrl from "../widget/assets/男性.svg"
import { resolveAgentAvatarSrc } from "../session/resolveAgentAvatarSrc"
import { knownSpeakerDisplayName } from "../session/resolveGroupSpeakerInfo"
import { speakerAvatarFallbackStyle } from "../session/speakerAvatarStyle"

const MessageView = Message.View

/**
 * 路线 1 后：MessageColumnView 仅负责「用户消息 + sticky 头像 + bot 标识」三件事。
 *
 * 已删除：StepsTriggerView 折叠按钮、回复持续时间显示、display-response/has-diffs 入参——
 * 这些在双区结构下用于展示和折叠步骤区，已被 AssistantTimelineView 扁平时间线取代。
 */
const props = defineProps<{
  userMessage: UserMessage
  attachmentParts: FilePart[]
  stickyParts: PartType[]
  variant: "default" | "chat" | undefined
  userAvatar?: string
  userName?: string
  botAvatar?: string
  botName?: string
  /** 本 turn 实际发言 agent（群组接力 synthetic 轮优先于全局 botName） */
  speakerAgent?: string
  syntheticUserTurn?: boolean
  /** 待办执行过渡语（如"开始执行 2 条待办..."），synthetic turn 时替代隐藏的用户消息 */
  todoTransitionText?: string
  /** 执行中：过渡行显示脉冲动画 */
  todoTransitionActive?: boolean
  /** 历史步骤已完成：冻结标识样式 */
  todoTransitionCompleted?: boolean
  /** 待办编排 execute_async 拟合轮（非群组接力 synthetic） */
  todoOrchestrationSynthetic?: boolean
  /** 当前 turn 是否处于活跃流式（用于决定 bot header 是否显示） */
  working: boolean
  /** 当前 turn 是否已有 reasoning/tool/text 等步骤产生（同样用于 bot header 显隐） */
  hasSteps: boolean
  i18n: I18nLike
  setStickyRef: (el: HTMLDivElement | undefined) => void
}>()

const transitionIcon = computed(() => {
  if (props.todoTransitionActive) return "◉"
  if (props.todoTransitionCompleted) return "✓"
  return "▶"
})

const resolveAgentInfo = inject<(rawName: string) => { displayName: string; avatarUrl?: string } | null>("agentInfoResolver", () => null)

const resolvedUserAvatar = computed(() => props.userAvatar || maleAvatarUrl)

function readMessageAgent(message: UserMessage | undefined): string | undefined {
  if (!message) return undefined
  const raw = (message as unknown as { agent?: string | { name?: string; id?: string } }).agent
  if (!raw) return undefined
  return typeof raw === "string" ? raw : raw.name || raw.id || undefined
}

const turnSpeakerAgent = computed(() => props.speakerAgent?.trim() || readMessageAgent(props.userMessage))

const perMessageAgentInfo = computed(() => {
  const rawName = turnSpeakerAgent.value
  return rawName ? resolveAgentInfo(rawName) : null
})

const showBotSpeakerHeader = computed(() => {
  if (!props.working && !props.hasSteps) return false
  if (!props.syntheticUserTurn) return true
  // 待办编排 synthetic：过渡行已标识步骤，不展示发言者头像/名称
  if (props.todoOrchestrationSynthetic) return false
  return Boolean(turnSpeakerAgent.value)
})

const resolvedBotName = computed(() => {
  if (perMessageAgentInfo.value?.displayName) return perMessageAgentInfo.value.displayName
  const agent = turnSpeakerAgent.value
  if (agent) {
    const known = knownSpeakerDisplayName(agent)
    if (known) return known
  }
  const resolveLabel = (raw?: string) => {
    if (!raw) return ""
    const info = resolveAgentInfo(raw)
    return info?.displayName ?? raw
  }
  if (props.working && props.botName) return resolveLabel(props.botName)
  return resolveLabel(props.botName)
})

const resolvedBotAvatar = computed(() => {
  if (perMessageAgentInfo.value?.avatarUrl) {
    return resolveAgentAvatarSrc(perMessageAgentInfo.value.avatarUrl)
  }
  if (props.working && props.botAvatar) return resolveAgentAvatarSrc(props.botAvatar)
  return resolveAgentAvatarSrc(props.botAvatar)
})

const botAvatarErrored = ref(false)
watch(resolvedBotAvatar, () => {
  botAvatarErrored.value = false
})
function onBotAvatarError() {
  botAvatarErrored.value = true
}

const displayedBotAvatar = computed(() => {
  if (botAvatarErrored.value) return undefined
  if (perMessageAgentInfo.value?.avatarUrl) {
    return resolveAgentAvatarSrc(perMessageAgentInfo.value.avatarUrl)
  }
  if (props.working && props.botAvatar) return resolveAgentAvatarSrc(props.botAvatar)
  const fallback = resolveAgentAvatarSrc(props.botAvatar)
  return fallback !== botAvatarUrl ? fallback : undefined
})

const fallbackSeatId = computed(() => {
  const agent = turnSpeakerAgent.value
  if (!agent) return "agent"
  return agent.startsWith("seat-") ? agent.slice("seat-".length) : agent
})
</script>

<style scoped>
.todo-transition-line {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 0 0 0 13px;
  margin: 0;
  font-size: var(--font-size-base);
  line-height: 1.5;
  color: rgba(0, 0, 0, 0.65);
}

.todo-transition-line__icon {
  color: #1677ff;
  font-size: var(--font-size-base);
}

.todo-transition-line--active .todo-transition-line__icon {
  color: #fa8c16;
  animation: todo-pulse 1.2s ease-in-out infinite;
}

.todo-transition-line--active .todo-transition-line__text {
  color: rgba(0, 0, 0, 0.78);
}

.todo-transition-line--completed {
  opacity: 0.92;
}

.todo-transition-line--completed .todo-transition-line__icon {
  color: #52c41a;
  font-size: var(--font-size-base);
  font-weight: 600;
}

.todo-transition-line--completed .todo-transition-line__text {
  color: rgba(0, 0, 0, 0.55);
}

@keyframes todo-pulse {
  0%,
  100% {
    opacity: 1;
  }
  50% {
    opacity: 0.35;
  }
}
</style>
