/**
 * 数组辅助方法
 *
 * 提供常见但标准库未提供的遍历变体。
 *
 * 核心功能：
 * - 自尾向头的 find（findLast）
 */
export class ArrayUtil {
  /**
   * 自数组末尾向前查找第一个满足谓词的元素
   *
   * @param items - 只读数组
   * @param predicate - 判断函数
   * @returns 命中的元素或 undefined
   */
  static findLast<T>(
    items: readonly T[],
    predicate: (item: T, index: number, items: readonly T[]) => boolean,
  ): T | undefined {
    for (let i = items.length - 1; i >= 0; i -= 1) {
      const item = items[i]
      if (predicate(item, i, items)) return item
    }
    return undefined
  }
}
