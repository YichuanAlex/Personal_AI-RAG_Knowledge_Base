/**
 * A2UI 通道锁（per-message turn-scoped mutex）
 *
 * 业务约束：单轮 assistant 回复（messageId 维度）下，A2UI 表单只允许出现在
 * `text`（reply）通道，不允许同时出现在 `reasoning` 通道；如果模型违约，前端
 * 选择 **首个完整渲染请求所在通道** 作为该轮的 owner，其它通道一律降级为
 * 普通代码块占位提示。
 *
 * 设计要点：
 * - 锁状态在内存中以 `messageId` 为 key 维护；
 * - 写锁仅在容器具备完整 a2ui-data 时获取一次，避免流式过程中误锁；
 * - 释放时机：调用方在 turn 结束/卸载时调用 `release(messageId)`；
 * - 线程安全：本类纯同步，浏览器单线程下天然安全；测试可在 Node 环境直接 import。
 */
export type A2uiChannel = "reasoning" | "text" | "tool" | "unknown"

export interface A2uiChannelLockResult {
  /** 是否拿到锁（即应执行渲染） */
  acquired: boolean
  /** 当前持锁的通道（acquired=true 时通常等于入参 channel） */
  owner: A2uiChannel | null
}

interface LockEntry {
  channel: A2uiChannel
  acquiredAt: number
}

export class A2uiChannelLock {
  /** messageId -> 持锁通道；key 为空字符串视作"未知 turn"，永不持锁 */
  private static readonly entries = new Map<string, LockEntry>()

  /**
   * 尝试为指定 messageId / channel 拿锁
   *
   * - 第一次某 messageId 调用：写入并返回 acquired=true
   * - 同一 messageId 同一 channel 复调：仍返回 acquired=true（同一通道允许多容器）
   * - 同一 messageId 跨 channel：返回 acquired=false，owner 即首发通道
   */
  static acquire(messageId: string | undefined | null, channel: A2uiChannel): A2uiChannelLockResult {
    const key = (messageId ?? "").trim()
    if (!key) return { acquired: false, owner: null }

    const existing = A2uiChannelLock.entries.get(key)
    if (!existing) {
      A2uiChannelLock.entries.set(key, { channel, acquiredAt: Date.now() })
      return { acquired: true, owner: channel }
    }
    if (existing.channel === channel) {
      return { acquired: true, owner: existing.channel }
    }
    return { acquired: false, owner: existing.channel }
  }

  /** 查询某 messageId 的持锁通道（不获取） */
  static peek(messageId: string | undefined | null): A2uiChannel | null {
    const key = (messageId ?? "").trim()
    if (!key) return null
    return A2uiChannelLock.entries.get(key)?.channel ?? null
  }

  /** 释放某 turn 的锁（卸载 / 重启会话时调用） */
  static release(messageId: string | undefined | null): void {
    const key = (messageId ?? "").trim()
    if (!key) return
    A2uiChannelLock.entries.delete(key)
  }

  /** 测试与开发用：清空所有锁 */
  static clearAll(): void {
    A2uiChannelLock.entries.clear()
  }

  /** 调试 helper：当前所有锁的 snapshot */
  static snapshot(): Array<{ messageId: string; channel: A2uiChannel; acquiredAt: number }> {
    return Array.from(A2uiChannelLock.entries.entries()).map(([messageId, entry]) => ({
      messageId,
      channel: entry.channel,
      acquiredAt: entry.acquiredAt,
    }))
  }
}