/**
 * 异步重试策略
 *
 * 对瞬时网络/IO 类失败按指数退避重试，避免把可恢复错误直接抛给上层。
 *
 * 核心功能：
 * - 可配置次数、初始延迟、倍数与上限（run）
 */
export type RetryOptions = {
  attempts?: number
  delay?: number
  factor?: number
  maxDelay?: number
  retryIf?: (error: unknown) => boolean
}

const TRANSIENT_MESSAGES = [
  "load failed",
  "network connection was lost",
  "network request failed",
  "failed to fetch",
  "econnreset",
  "econnrefused",
  "etimedout",
  "socket hang up",
]

function isTransientError(error: unknown): boolean {
  if (!error) return false
  const message = String(error instanceof Error ? error.message : error).toLowerCase()
  return TRANSIENT_MESSAGES.some((m) => message.includes(m))
}

export class Retry {
  /**
   * 执行异步函数，失败时在满足 retryIf 时退避重试
   *
   * @param fn - 无参异步任务
   * @param options - 次数、延迟与重试条件
   * @returns fn 的解析结果
   */
  static async run<T>(fn: () => Promise<T>, options: RetryOptions = {}): Promise<T> {
    const { attempts = 3, delay = 500, factor = 2, maxDelay = 10000, retryIf = isTransientError } = options

    let lastError: unknown
    for (let attempt = 0; attempt < attempts; attempt++) {
      try {
        return await fn()
      } catch (error) {
        lastError = error
        if (attempt === attempts - 1 || !retryIf(error)) throw error
        const wait = Math.min(delay * Math.pow(factor, attempt), maxDelay)
        await new Promise((resolve) => setTimeout(resolve, wait))
      }
    }
    throw lastError
  }
}
