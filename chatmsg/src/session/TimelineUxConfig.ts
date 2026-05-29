import type { Part as PartType, ToolPart } from "../shared/sdk"
import type { ReasoningDisplay } from "./types"

/**
 * 与 agentrt.yaml `ui.timeline` 对齐的时间线展示偏好（缺省与 YAML 默认一致）
 *
 * 路线 1 升级：原 `show_reasoning_summary: boolean` 已废弃，统一改为枚举
 * `reasoning_display: hidden | auto-collapse | always`，由后端 `ui.timeline.reasoning_display`
 * 下发；非法/缺失值统一回退为 `always`。
 */
export type TimelineUx = {
  /** reasoning 展示模式（默认 auto-collapse） */
  reasoning_display: ReasoningDisplay
  expand_shell_tools: boolean
  expand_edit_tools: boolean
}

/** Shell 类工具：时间线内默认展开由 expand_shell_tools 控制 */
const shellTimelineTools = new Set<string>(["bash"])

/** 编辑类工具：时间线内默认展开由 expand_edit_tools 控制 */
const editTimelineTools = new Set<string>(["edit", "write", "apply_patch", "patch", "multiedit"])

const REASONING_DISPLAY_VALUES: ReadonlySet<ReasoningDisplay> = new Set<ReasoningDisplay>([
  "hidden",
  "auto-collapse",
  "always",
])

function normalizeReasoningDisplay(value: unknown): ReasoningDisplay {
  if (typeof value === "string" && REASONING_DISPLAY_VALUES.has(value as ReasoningDisplay)) {
    return value as ReasoningDisplay
  }
  return "auto-collapse"
}

/**
 * 从 GET /config 返回体解析时间线 UI 偏好
 *
 * 未配置字段视为默认值（reasoning_display=auto-collapse；shell/edit 默认折叠）。
 *
 * @param config - `config.get` 的 JSON 对象
 * @returns 归一化后的时间线偏好
 */
export function timelineUxFromConfig(config: unknown): TimelineUx {
  const root = config as Record<string, unknown> | null | undefined
  const ui = root?.ui as Record<string, unknown> | undefined
  const timeline = ui?.timeline as Record<string, unknown> | undefined
  return {
    reasoning_display: normalizeReasoningDisplay(timeline?.reasoning_display),
    expand_shell_tools: timeline?.expand_shell_tools !== false,
    expand_edit_tools: timeline?.expand_edit_tools !== false,
  }
}

/**
 * 时间线内工具块初始展开状态（仅作用于 shell / 编辑类工具，其它返回 undefined 沿用各工具组件自身逻辑）
 *
 * @param part - 消息片段
 * @param ux - 归一化后的时间线偏好
 * @returns 传给 {@link PartRenderer.View} 的 defaultOpen；undefined 表示不覆盖
 */
export function timelineToolDefaultOpen(part: PartType, ux: TimelineUx): boolean | undefined {
  if (part.type !== "tool") return undefined
  const tool = (part as ToolPart).tool
  if (shellTimelineTools.has(tool)) return ux.expand_shell_tools
  if (editTimelineTools.has(tool)) return ux.expand_edit_tools
  return undefined
}
