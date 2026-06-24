import type { AssistantMessage, Part as PartType } from "../shared/sdk/client"
import type { ContextToolPart } from "./PartUtils"

/** 时间线分组条目（AssistantTimelineView groups 输出） */
export type TimelineGroupEntry =
  | {
      kind: "part"
      key: string
      messageID: string
      message: AssistantMessage
      part: PartType
      textSegment?: "transition" | "final"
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

/** 过程区展示条目：单组或 Activity Band */
export type TimelineDisplayEntry =
  | { kind: "group"; group: TimelineGroupEntry }
  | {
      kind: "activity-band"
      key: string
      groups: TimelineGroupEntry[]
      /** 前有不可见的结构边界（如隐藏的 transition）时禁止与下一 band 合并 */
      sealed?: boolean
    }

/** 平铺过程区条目（仅 group，无 activity-band） */
export type TimelineGroupDisplayEntry = Extract<TimelineDisplayEntry, { kind: "group" }>
