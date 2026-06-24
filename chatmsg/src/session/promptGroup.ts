import { fetchGroupStatus, resolveBoundGroupId } from "./SessionApi"
import type { GroupRoutingPayload } from "./groupRouting"
import {
  isGroupPickerMode,
  pickerStorageKey,
  readSessionPickerGroupId,
} from "../prompt/agentPickerDisplayMode"

/**
 * prompt_async 请求体中的群会商上下文（v0.7）。
 *
 * - 会话级：`id` + `active` → 写入 session.data，后台自发路径（叫席、turn 回调）可读
 * - 本条消息级：`routing` → 仅影响当前 prompt 的路由决策，可选
 *
 * @see SessionApi.postPromptAsync
 */
export type PromptGroup = {
  /** 群定义 ID，如 stock-team（不是 agent 名） */
  id: string
  /** 默认 true；false 表示显式退群 */
  active?: boolean
  /** slash / @ 等显式路由；普通群发言可省略 */
  routing?: PromptGroupRouting
}

/**
 * 单条用户消息的群路由。合并原顶层 groupRouting 字段。
 */
export type PromptGroupRouting = {
  mode?: "host" | "direct"
  seatIds?: string[]
  utteranceKind?: string
  slashCommand?: string
  source?: "slash" | "mention" | "chip"
  resolvedBy?: string
}

/**
 * 提交 prompt 时组装 {@link PromptGroup}。
 * 群已 bound 或 picker 为群模式时带 `id`+`active`；有 routing 时即使 picker 仍是 agent 模式也须带 group。
 */
export async function resolvePromptGroupForSubmit(
  sessionId: string | undefined,
  directory: string | undefined,
  groupRouting: GroupRoutingPayload | null,
): Promise<PromptGroup | null> {
  if (!sessionId?.trim() || !directory?.trim()) return null
  const sid = sessionId.trim()
  const dir = directory.trim()
  const storageKey = pickerStorageKey(sid, dir)
  const inGroupPicker = isGroupPickerMode(sid, dir)

  let groupId =
    (inGroupPicker ? readSessionPickerGroupId(storageKey) : undefined) ?? undefined
  const status =
    groupId && (inGroupPicker || !groupRouting) ? null : await fetchGroupStatus(sid, dir)
  if (!groupId) {
    groupId = resolveBoundGroupId(status)
  }

  const shouldSend = Boolean(groupRouting) || inGroupPicker || Boolean(status?.bound)
  if (!shouldSend || !groupId) return null

  return {
    id: groupId,
    active: true,
    routing: groupRouting ?? undefined,
  }
}
