import type { ToolPart } from "../../shared/sdk"
import { SessionDataContext } from "../../session/SessionDataContext"
import { PartRenderer, type PartComponent } from "../registry/PartRenderer"
import { PartSessionTools } from "./PartSessionTools"
import { PartToolInfo, type ToolInfo } from "./PartToolInfo"

export type { ToolInfo } from "./PartToolInfo"

/**
 * 消息 Part 模块门面
 *
 * 对外提供：会话 tool parts 查询、工具展示元信息、自定义 part 类型注册。
 * 具体 PART 与 Tool 的 UI 注册由 `entry/MessagePart.tsx` 通过副作用模块加载。
 */
export class Part {
  /**
   * 收集指定会话下所有 assistant 消息中的 tool part
   *
   * @param store - 会话 store
   * @param sessionId - 会话 ID
   */
  static getSessionToolParts(
    store: ReturnType<typeof SessionDataContext.use>["store"],
    sessionId: string,
  ): ToolPart[] {
    return PartSessionTools.list(store, sessionId)
  }

  /**
   * 解析内置工具名的图标与标题
   */
  static getToolInfo(
    tool: string,
    input: any = {},
    i18n: Parameters<typeof PartToolInfo.get>[2],
  ): ToolInfo {
    return PartToolInfo.get(tool, input, i18n)
  }

  /**
   * 注册自定义 `part.type` → 展示组件
   *
   * @param type - 与 SDK Part.type 一致
   * @param component - Vue 组件
   */
  static registerPartComponent(type: string, component: PartComponent): void {
    PartRenderer.registerPartComponentImpl(type, component)
  }
}
