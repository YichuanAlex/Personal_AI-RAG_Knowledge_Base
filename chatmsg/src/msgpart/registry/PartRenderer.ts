import type { Component } from "vue"
import type { Message as MessageType, Part as PartType } from "../../shared/sdk"
export interface MessageProps {
  message: MessageType
  parts: PartType[]
  toolDefaultOpen?: (part: PartType) => boolean | undefined
}

export interface MessagePartProps {
  part: PartType
  message: MessageType
  hideDetails?: boolean
  /** inline 时间线过程步骤：失败时用紧凑工具行 + 右侧错误圆点 */
  compactToolError?: boolean
  defaultOpen?: boolean
}

export type PartComponent = Component<MessagePartProps>

/**
 * SDK 消息 Part 的前端渲染器（Vue 版）
 *
 * 维护 `part.type` → Vue 组件映射，通过 `View` 用 `<component :is="">` 挂载；
 * 映射由 `entry/MessagePart.ts` 加载时注册。
 */
export class PartRenderer {
  static readonly mapping: Record<string, PartComponent | undefined> = {}

  static registerPartComponentImpl(type: string, component: PartComponent): void {
    PartRenderer.mapping[type] = component
  }
}

/** 与 `PartRenderer.mapping` 同一对象引用，供 `parts/` 等模块直接写表 */
export const PART_MAPPING: Record<string, PartComponent | undefined> = PartRenderer.mapping

export type { ToolComponent } from "./ToolRegistry"