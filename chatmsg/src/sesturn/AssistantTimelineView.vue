<template>
  <div data-slot="session-turn-timeline" :aria-hidden="working">
    <template v-for="entry in groups" :key="entry.key">
      <ContextToolGroupView
        v-if="entry.kind === 'context'"
        :parts="entry.parts"
        :busy="isToolGroupBusy(entry)"
      />
      <McpToolGroupView
        v-else-if="entry.kind === 'mcp'"
        :parts="entry.parts"
        :server="entry.server"
        :busy="isToolGroupBusy(entry)"
      />
      <div
        v-else
        :data-message-id="entry.messageID"
        :data-part-id="entry.part.id"
        :data-part-type="entry.part.type"
        :data-final-text="entry.part.id === finalTextPartID ? '' : undefined"
        :data-text-segment="entry.part.type === 'text' ? entry.textSegment : undefined"
      >
        <ReasoningCardView
          v-if="entry.part.type === 'reasoning'"
          :part="(entry.part as ReasoningPart)"
          :message="entry.message"
          :reasoning-display="reasoningDisplay"
          :working="working"
          :content-after="entry.contentAfterReasoning ?? false"
          :promote-as-sole-reply="
            promoteReasoningAsReply && entry.part.id === lastVisibleReasoningPartId
          "
        />
        <WriteFileActivityView
          v-else-if="isFileWriteTimelinePart(entry.part)"
          :part="(entry.part as ToolPart)"
          :message="entry.message"
          :working="working"
          :allow-first-seen-hold="entry.messageID === latestAssistantMessageID"
        />
        <PartRendererView
          v-else
          :part="entry.part"
          :message="(entry.message as any)"
          :default-open="toolDefaultOpenFor(entry.part)"
        />
      </div>
    </template>
    <div
      v-if="error && !hasToolPartError && Boolean((errorDisplayMessage ?? '').trim())"
      class="error-card mt-2 rounded border border-red-200 bg-red-50/90 p-2 text-sm text-red-800"
    >
      {{ errorDisplayMessage }}
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from "vue"
import {
  type AssistantMessage,
  type Part as PartType,
  type ReasoningPart,
  type ToolPart,
} from "../shared/sdk/client"
import { SessionDataContext } from "../session/SessionDataContext"
import { GlobalSyncContext } from "../runtime/sync/GlobalSyncContext"
import { timelineToolDefaultOpen, timelineUxFromConfig } from "../session/TimelineUxConfig"
import PartRendererView from "../msgpart/registry/PartRendererView.vue"
import ContextToolGroupView from "./ContextToolGroupView.vue"
import McpToolGroupView from "./McpToolGroupView.vue"
import ReasoningCardView from "./ReasoningCardView.vue"
import WriteFileActivityView from "./WriteFileActivityView.vue"
import { isFileWriteActivityTool } from "./fileWriteActivity"
import { shouldShowTodosToolInTimeline } from "../session/sessionTodoUiState"
import { PartUtils, type ContextToolPart } from "./PartUtils"
import type { ReasoningDisplay } from "./ViewProps"

const props = defineProps<{
  /** 当前 turn 全部 assistant 消息（按时间顺序） */
  assistantMessages: AssistantMessage[]
  /** 路线 1：最后一段非空 text 的 partID，timeline 上据此为「最终回复」加 data 属性 */
  finalTextPartID: string | undefined
  /** reasoning 显示模式 */
  reasoningDisplay: ReasoningDisplay
  /** 当前是否处于活跃流式 */
  working: boolean
  /** 异常提示（兼容旧 ExpandedStepsView 的 error 区） */
  error?: unknown
  errorDisplayMessage?: string
}>()

const data = SessionDataContext.use()
const sync = GlobalSyncContext.use()

const timelineUx = computed(() => timelineUxFromConfig(sync.data.config))

const emptyParts: PartType[] = []

/** 当有 tool part 处于 error 状态时，底部错误卡片不再重复显示（ToolPartDisplay 已展示） */
const hasToolPartError = computed(() => {
  for (const msg of props.assistantMessages) {
    const msgParts = data.store.part[msg.id] ?? emptyParts
    for (const p of msgParts) {
      if (p?.type === "tool" && (p as { state?: { status?: string } }).state?.status === "error") return true
    }
  }
  return false
})

/**
 * 把所有 assistant 消息的 part 拍平成 (messageID, part) 序列；
 * 顺序保证：消息按 assistantMessages 顺序，每条消息内 part 按出现顺序。
 */
const flatItems = computed(() => {
  const items: { messageID: string; message: AssistantMessage; part: PartType }[] = []
  for (const msg of props.assistantMessages) {
    const parts = data.store.part[msg.id] ?? emptyParts
    for (const p of parts) {
      if (!p) continue
      items.push({ messageID: msg.id, message: msg, part: p })
    }
  }
  return items
})

const visibleItems = computed(() => {
  return flatItems.value.filter((x) => {
    if (!PartUtils.isVisibleAssistantPart(x.part, props.reasoningDisplay)) return false
    if (x.part.type === "tool") {
      const tp = x.part as ToolPart
      if (tp.tool === "todo_add") {
        return shouldShowTodosToolInTimeline(data.store, x.message.sessionID, x.messageID, tp.id, tp)
      }
    }
    return true
  })
})

/** 无 text 最终回复时，最后一段 reasoning 作为可见交付展开 */
const lastVisibleReasoningPartId = computed(() => {
  for (let i = visibleItems.value.length - 1; i >= 0; i--) {
    if (visibleItems.value[i]?.part.type === "reasoning") {
      return visibleItems.value[i].part.id
    }
  }
  return undefined
})

const promoteReasoningAsReply = computed(() => !props.finalTextPartID && !!lastVisibleReasoningPartId.value)

/**
 * 给 text part 标记其在当前 turn 的「分段索引」：
 * - "transition" ：非最后一段，作为流式过程中的过渡语，UI 弱化
 * - "final"      ：最后一段非空 text，UI 突出（最终回复）
 */
type Group =
  | {
      kind: "part"
      key: string
      messageID: string
      message: AssistantMessage
      part: PartType
      textSegment?: "transition" | "final"
      /** reasoning part 之后是否已有非空 text/tool 出现（用于即时折叠） */
      contentAfterReasoning?: boolean
    }
  | {
      kind: "context"
      key: string
      parts: { messageID: string; message: AssistantMessage; part: ContextToolPart }[]
    }
  | {
      kind: "mcp"
      key: string
      server: string
      parts: { messageID: string; message: AssistantMessage; part: ContextToolPart }[]
    }

const groups = computed<Group[]>(() => {
  const items = visibleItems.value
  const result: Group[] = []

  /**
   * 同时维护两类「连续工具缓冲」：
   * - context：连续 read/glob/grep/list
   * - mcp：连续同 server 的 MCP 工具
   *
   * 任一缓冲在遇到不匹配 item 时 flush 成一个 Group 推入 result。
   */
  let ctxStart = -1
  let mcpStart = -1
  let mcpServer: string | undefined

  const flushContext = (endIdx: number) => {
    if (ctxStart < 0) return
    const slice = items
      .slice(ctxStart, endIdx + 1)
      .map((x) => ({ messageID: x.messageID, message: x.message, part: x.part as ContextToolPart }))
    if (slice.length > 0) {
      result.push({ kind: "context", key: `context:${slice[0].part.id}`, parts: slice })
    }
    ctxStart = -1
  }

  const flushMcp = (endIdx: number) => {
    if (mcpStart < 0 || !mcpServer) return
    const slice = items
      .slice(mcpStart, endIdx + 1)
      .map((x) => ({ messageID: x.messageID, message: x.message, part: x.part as ContextToolPart }))
    if (slice.length > 0) {
      result.push({
        kind: "mcp",
        key: `mcp:${mcpServer}:${slice[0].part.id}`,
        server: mcpServer,
        parts: slice,
      })
    }
    mcpStart = -1
    mcpServer = undefined
  }

  items.forEach((item, idx) => {
    // 1) Context group：连续 read/glob/grep/list（与 MCP 互斥）
    if (PartUtils.isContextGroupTool(item.part)) {
      flushMcp(idx - 1)
      if (ctxStart < 0) ctxStart = idx
      return
    }
    // 2) MCP group：连续同一 server（与 context 互斥；server 切换时 flush 重起）
    if (PartUtils.isMcpTool(item.part)) {
      flushContext(idx - 1)
      const server = PartUtils.getMcpServer(item.part)
      if (!server) {
        // 没有 server 信息（兼容旧数据）：当作普通 part 渲染
        flushMcp(idx - 1)
      } else if (mcpServer && mcpServer !== server) {
        // server 切换：先 flush 上一组
        flushMcp(idx - 1)
        mcpStart = idx
        mcpServer = server
        return
      } else if (mcpStart < 0) {
        mcpStart = idx
        mcpServer = server
        return
      } else {
        // 同 server，继续累积
        return
      }
    }

    // 3) 其他 part：先 flush 两个缓冲，再以普通 part 入列
    flushContext(idx - 1)
    flushMcp(idx - 1)

    // 判断 reasoning part 之后是否已有非空 text 或 tool 出现
    const contentAfterReasoning =
      item.part.type === "reasoning"
        ? items.slice(idx + 1).some((later) => {
            if (later.part.type === "text" && (later.part as { text?: string }).text?.trim()) return true
            if (later.part.type === "tool") return true
            return false
          })
        : undefined

    result.push({
      kind: "part",
      key: `part:${item.messageID}:${item.part.id}`,
      messageID: item.messageID,
      message: item.message,
      part: item.part,
      textSegment:
        item.part.type === "text"
          ? item.part.id === props.finalTextPartID
            ? "final"
            : "transition"
          : undefined,
      contentAfterReasoning,
    })
  })

  // 收尾 flush
  flushContext(items.length - 1)
  flushMcp(items.length - 1)
  return collapseReasoningRuns(result)
})

/** 连续多条 reasoning 只保留最后一条，避免执行中刷屏「已思考 N 秒」 */
function collapseReasoningRuns(groups: Group[]): Group[] {
  const out: Group[] = []
  let i = 0
  while (i < groups.length) {
    const g = groups[i]
    if (g.kind !== "part" || g.part.type !== "reasoning") {
      out.push(g)
      i++
      continue
    }
    let j = i
    while (j < groups.length) {
      const candidate = groups[j]
      if (candidate.kind !== "part" || candidate.part.type !== "reasoning") break
      j++
    }
    const run = groups.slice(i, j)
    if (run.length > 1) {
      out.push(run[run.length - 1])
    } else {
      out.push(...run)
    }
    i = j
  }
  return out
}

const lastEntry = computed(() => groups.value.at(-1))
const latestAssistantMessageID = computed(() => props.assistantMessages.at(-1)?.id ?? "")

/** 判断工具组是否仍有 part 在运行（pending/running） */
function isGroupBusy(parts: { messageID: string; message: AssistantMessage; part: ContextToolPart }[]): boolean {
  return parts.some((x) => {
    const state = (x.part as { state?: { status?: string } }).state
    return state?.status === "pending" || state?.status === "running"
  })
}

/**
 * 折叠组是否显示 busy 整卡扫光：
 * - 任一条 part 为 pending/running；或
 * - 本会话仍在 working 且该组为时间线最后一项（避免 MCP 等仅在 completed 落库、间隔内无 running 时整段无动画，只剩次数跳变）
 */
function isToolGroupBusy(entry: Group): boolean {
  if (entry.kind !== "context" && entry.kind !== "mcp") return false
  if (isGroupBusy(entry.parts)) return true
  if (!props.working) return false
  return lastEntry.value?.key === entry.key
}

function toolDefaultOpenFor(part: PartType) {
  return timelineToolDefaultOpen(part, timelineUx.value)
}

function isFileWriteTimelinePart(part: PartType): boolean {
  return isFileWriteActivityTool(part)
}
</script>
