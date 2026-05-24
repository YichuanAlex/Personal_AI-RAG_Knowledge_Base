import { randomBytes } from "crypto"

/**
 * 时间序 + 随机后缀的 ID 生成器
 *
 * 在同一毫秒内的多次调用通过递增计数保证单调性，可选降序编码以支持字典序与创建时间反向一致等场景。
 *
 * 核心功能：
 * - 升序 ID（ascending）
 * - 降序 ID（descending）
 * - 自定义时间戳的 create
 */
export class Identifier {
  /** 随机 base62 后缀参与长度（总长度减去时间 hex 部分） */
  private static readonly LENGTH = 26

  /** 上一毫秒时间戳，用于同毫秒内单调递增 */
  private static lastTimestamp = 0

  /** 同毫秒内的调用计数 */
  private static counter = 0

  /**
   * 生成升序（时间正向）ID
   *
   * @returns 十六进制时间片 + base62 随机后缀
   */
  static ascending(): string {
    return Identifier.create(false)
  }

  /**
   * 生成降序 ID（时间位取反，便于特定排序需求）
   *
   * @returns 十六进制时间片 + base62 随机后缀
   */
  static descending(): string {
    return Identifier.create(true)
  }

  /**
   * 生成固定长度的 base62 字符串
   *
   * @param length - 字符数
   * @returns 仅含 0-9A-Za-z 的随机串
   */
  private static randomBase62(length: number): string {
    const chars = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
    let result = ""
    const bytes = randomBytes(length)
    for (let i = 0; i < length; i++) {
      const b = bytes[i]!
      result += chars[b % 62]
    }
    return result
  }

  /**
   * 按是否降序与时间戳生成 ID
   *
   * @param descending - 为 true 时对时间位取反
   * @param timestamp - 可选毫秒时间戳，默认 `Date.now()`
   * @returns 拼接后的 ID 字符串
   */
  static create(descending: boolean, timestamp?: number): string {
    const currentTimestamp = timestamp ?? Date.now()

    if (currentTimestamp !== Identifier.lastTimestamp) {
      Identifier.lastTimestamp = currentTimestamp
      Identifier.counter = 0
    }
    Identifier.counter++

    let now = BigInt(currentTimestamp) * BigInt(0x1000) + BigInt(Identifier.counter)

    now = descending ? ~now : now

    const timeBytes = Buffer.alloc(6)
    for (let i = 0; i < 6; i++) {
      timeBytes[i] = Number((now >> BigInt(40 - 8 * i)) & BigInt(0xff))
    }

    return timeBytes.toString("hex") + Identifier.randomBase62(Identifier.LENGTH - 12)
  }
}
