import type { SessionPageState } from "./SessionPage.types"

/**
 * 标签页归一化与去重工具
 *
 * file:// 形式的 tab 需要通过 deps.file.tab() 转换为实际路径；
 * 去重时用 Set 保证不重复。
 */
export function createTabNormalizer(normalizeFn: (tab: string) => string) {
  const normalizeTab = (tab: string): string =>
    tab.startsWith("file://") ? normalizeFn(tab) : tab

  const normalizeTabs = (list: string[]): string[] => {
    const seen = new Set<string>()
    const next: string[] = []
    for (const item of list) {
      const value = normalizeTab(item)
      if (seen.has(value)) continue
      seen.add(value)
      next.push(value)
    }
    return next
  }

  return { normalizeTab, normalizeTabs }
}

/**
 * 滚动控制器依赖构建器
 *
 * 从 state 对象中提取 ScrollController 所需的依赖字段，
 * 避免在 PageHandlers 和 SessionPageEffects 中重复构建。
 */
export function getScrollDeps(
  state: SessionPageState,
  scheduleTurnBackfill: () => void,
): import("../session/ScrollController").ScrollControllerDeps {
  return {
    scroller: () => state.refs.scroller,
    autoScroll: state.autoScroll,
    visibleUserMessages: state.visibleUserMessages,
    setStoreMessageId: (id) => state.setStore("messageId", id),
    storeMessageId: () => state.store.messageId,
    storeTurnStart: () => state.store.turnStart,
    setStoreTurnStart: (start) => state.setStore("turnStart", start),
    scheduleTurnBackfill,
  }
}

/**
 * 轮次回填依赖构建器
 */
export function getBackfillDeps(
  state: SessionPageState,
): import("../sesturn/TurnBackfill").TurnBackfillDeps {
  return {
    scroller: () => state.refs.scroller,
    storeTurnStart: () => state.store.turnStart,
    setStoreTurnStart: (start) => state.setStore("turnStart", start),
  }
}