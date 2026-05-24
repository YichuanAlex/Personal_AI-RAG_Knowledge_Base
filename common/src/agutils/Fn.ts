import { z } from "zod"

/**
 * Zod 校验的函数包装
 *
 * 将运行时解析与业务回调组合为单函数，并保留原始 schema 与跳过 parse 的 escape hatch。
 *
 * 核心功能：
 * - 从 schema 与回调构造可解析函数（from）
 */
export class Fn {
  /**
   * 返回先 parse 再调用 cb 的函数；附带 `force`（跳过 parse）与 `schema`
   *
   * @param schema - Zod 类型
   * @param cb - 已校验输入上的业务逻辑
   * @returns 包装后的函数（含 force、schema）
   */
  static from<T extends z.ZodType, Result>(schema: T, cb: (input: z.infer<T>) => Result) {
    const result = (input: z.infer<T>) => {
      const parsed = schema.parse(input)
      return cb(parsed)
    }
    result.force = (input: z.infer<T>) => cb(input)
    result.schema = schema
    return result
  }
}
