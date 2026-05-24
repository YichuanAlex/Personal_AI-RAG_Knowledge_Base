import type { HandoffSession } from "./types"

const HANDOFF_MAX = 40

/**
 * 会话 handoff 缓存
 *
 * 在会话切换或新建之间暂存 prompt 草稿、打开文件与终端标题等，按 LRU 淘汰。
 *
 * 核心功能：
 * - `session` / `terminal` 两个 Map 的写入与容量控制
 * - `setSessionHandoff` 合并补丁
 */
export class SessionHandoffStore {
  readonly session = new Map<string, HandoffSession>()
  readonly terminal = new Map<string, string[]>()

  /**
   * 插入并淘汰超出上限的项（保留最近 HANDOFF_MAX 个）。
   */
  touch<K, V>(map: Map<K, V>, key: K, value: V): void {
    map.delete(key)
    map.set(key, value)
    while (map.size > HANDOFF_MAX) {
      const first = map.keys().next().value
      if (first === undefined) return
      map.delete(first)
    }
  }

  /**
   * 合并更新某 key 的 session handoff。
   */
  setSessionHandoff(key: string, patch: Partial<HandoffSession>): void {
    const prev = this.session.get(key) ?? { prompt: "", files: {} }
    this.touch(this.session, key, { ...prev, ...patch })
  }

  /** 按 key 获取 handoff 会话快照 */
  getSession(key: string): HandoffSession | undefined {
    return this.session.get(key)
  }
}

export const HANDOFF_MAX_SIZE = HANDOFF_MAX
