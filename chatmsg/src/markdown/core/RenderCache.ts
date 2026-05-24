import type { MarkdownCacheEntry } from "./markdown-types"

/**
 * Markdown HTML 解析结果 LRU 缓存
 *
 * 按 cacheKey（或内容 checksum）复用已净化 HTML，减少流式场景下重复 parse。
 */
export class RenderCache {
  /** 最多保留的条目数 */
  private static readonly max = 200

  private static readonly cache = new Map<string, MarkdownCacheEntry>()

  /**
   * @param key - 缓存键
   * @returns 命中条目或 undefined
   */
  static get(key: string): MarkdownCacheEntry | undefined {
    return RenderCache.cache.get(key)
  }

  /**
   * 写入并刷新 LRU 顺序（先删再 set）；超容量时删除最旧键
   *
   * @param key - 缓存键
   * @param value - hash + html
   */
  static touch(key: string, value: MarkdownCacheEntry): void {
    const c = RenderCache.cache
    c.delete(key)
    c.set(key, value)

    if (c.size <= RenderCache.max) return

    const first = c.keys().next().value
    if (!first) return
    c.delete(first)
  }
}
