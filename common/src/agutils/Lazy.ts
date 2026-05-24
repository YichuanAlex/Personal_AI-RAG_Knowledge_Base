/**
 * 惰性求值包装
 *
 * 首次访问时才执行工厂函数并缓存结果，适用于启动时不宜立即加载的重资源。
 *
 * 核心功能：
 * - 创建惰性 getter（create）
 */
export class Lazy {
  /**
   * 返回一个无参函数，首次调用时执行 fn 并缓存返回值
   *
   * @param fn - 值工厂
   * @returns 惰性取值函数
   */
  static create<T>(fn: () => T): () => T {
    let value: T | undefined
    let loaded = false

    return (): T => {
      if (loaded) return value as T
      loaded = true
      value = fn()
      return value as T
    }
  }
}
