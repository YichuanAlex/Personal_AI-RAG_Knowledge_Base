import z from "zod"

/**
 * 带 Zod schema 的结构化具名错误基类
 *
 * 通过工厂方法按名称与 data schema 派生子类，便于序列化、判别与 OpenAPI/SDK 对齐。
 *
 * 核心功能：
 * - 按名称与 data 类型创建错误子类（create）
 * - 预置 Unknown 错误类型
 */
export abstract class NamedError extends Error {
  abstract schema(): z.core.$ZodType
  abstract toObject(): { name: string; data: any }

  /**
   * 创建一个具名错误类，包含静态 Schema 与 isInstance 判别
   *
   * @param name - 错误类型字面量名
   * @param data - data 字段的 Zod 定义
   * @returns 可实例化的错误类构造函数
   */
  static create<Name extends string, Data extends z.core.$ZodType>(name: Name, data: Data) {
    const schema = z
      .object({
        name: z.literal(name),
        data,
      })
      .meta({
        ref: name,
      })
    const result = class extends NamedError {
      public static readonly Schema = schema

      public override readonly name = name as Name

      constructor(
        public readonly data: z.input<Data>,
        options?: ErrorOptions,
      ) {
        super(name, options)
        this.name = name
      }

      static isInstance(input: any): input is InstanceType<typeof result> {
        return typeof input === "object" && "name" in input && input.name === name
      }

      schema() {
        return schema
      }

      toObject() {
        return {
          name: name,
          data: this.data,
        }
      }
    }
    Object.defineProperty(result, "name", { value: name })
    return result
  }

  /** 未分类错误时的兜底类型 */
  public static readonly Unknown = NamedError.create(
    "UnknownError",
    z.object({
      message: z.string(),
    }),
  )
}
