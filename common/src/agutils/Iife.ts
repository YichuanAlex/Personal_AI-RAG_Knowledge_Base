/**
 * 立即执行函数包装
 *
 * 在表达式位置执行副作用或计算并返回值，常用于缩短临时作用域。
 *
 * 核心功能：
 * - 同步 IIFE（run）
 */
export class Iife {
  /**
   * 立即调用 fn 并返回其结果
   *
   * @param fn - 无参函数
   * @returns fn 的返回值
   */
  static run<T>(fn: () => T): T {
    return fn()
  }
}
