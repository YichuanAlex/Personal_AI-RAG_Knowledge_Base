import type { ToolPart } from "../../shared/sdk"
import type { SessionDataContext } from "../../session/SessionDataContext"

type SessionStore = ReturnType<typeof import("../../session/SessionDataContext").SessionDataContext.use>["store"]

/**
 * 会话内 Tool 类 Part 的收集器
 *
 * 从会话 store 中遍历 assistant 消息及其 parts，筛出 type 为 tool 的条目。
 */
export class PartSessionTools {
  /**
   * 收集指定会话下所有 assistant 消息中的 tool part
   *
   * @param store - 会话数据 store
   * @param sessionId - 会话 ID
   * @returns tool 类型 part 列表
   */
  static list(store: SessionStore, sessionId: string): ToolPart[] {
    const messages = store.message[sessionId]?.filter((m) => m.role === "assistant")
    if (!messages) return []

    const parts: ToolPart[] = []
    for (const m of messages) {
      const msgParts = store.part[m.id]
      if (msgParts) {
        for (const p of msgParts) {
          if (p && p.type === "tool") parts.push(p as ToolPart)
        }
      }
    }
    return parts
  }
}
