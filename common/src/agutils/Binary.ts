/**
 * 有序数组上的二分工具
 *
 * 在按 compare 提取出的字符串 id 有序排列的数组上做查找与插入，保持排序不变式。
 *
 * 核心功能：
 * - 二分查找（search）
 * - 按序插入（insert）
 */
export class Binary {
  /**
   * 在有序数组中查找与给定 id 相等的元素
   *
   * @param array - 已按 compare 结果升序排列
   * @param id - 目标 id
   * @param compare - 从元素取出用于比较的 id 字符串
   * @returns 是否命中与应插入位置（未命中时 index 为第一个大于 id 的下标）
   */
  static search<T>(array: T[], id: string, compare: (item: T) => string): { found: boolean; index: number } {
    let left = 0
    let right = array.length - 1

    while (left <= right) {
      const mid = Math.floor((left + right) / 2)
      const midId = compare(array[mid])

      if (midId === id) {
        return { found: true, index: mid }
      } else if (midId < id) {
        left = mid + 1
      } else {
        right = mid - 1
      }
    }

    return { found: false, index: left }
  }

  /**
   * 将元素插入到有序数组中的正确位置（原地 splice）
   *
   * @param array - 已按 compare 升序
   * @param item - 待插入项
   * @param compare - 从元素取出比较键
   * @returns 同一数组引用
   */
  static insert<T>(array: T[], item: T, compare: (item: T) => string): T[] {
    const id = compare(item)
    let left = 0
    let right = array.length

    while (left < right) {
      const mid = Math.floor((left + right) / 2)
      const midId = compare(array[mid])

      if (midId < id) {
        left = mid + 1
      } else {
        right = mid
      }
    }

    array.splice(left, 0, item)
    return array
  }
}
