import { z } from "zod"

export type ToolContext = {
  sessionID: string
  messageID: string
  agent: string
  /**
   * Current project directory for this session.
   * Prefer this over process.cwd() when resolving relative paths.
   */
  directory: string
  /**
   * Project worktree root for this session.
   * Useful for generating stable relative paths (e.g. path.relative(worktree, absPath)).
   */
  worktree: string
  abort: AbortSignal
  metadata(input: { title?: string; metadata?: { [key: string]: any } }): void
  ask(input: AskInput): Promise<void>
}

type AskInput = {
  permission: string
  patterns: string[]
  always: string[]
  metadata: { [key: string]: any }
}

/**
 * 插件工具定义工厂
 *
 * 用 Zod 描述参数并在 execute 中返回字符串结果，供 agentrt 插件系统注册自定义工具。
 *
 * 核心功能：
 * - 构造带 description/args/execute 的工具定义（define）
 * - 暴露 zod 根对象供链式 schema（schema）
 */
export class PluginTool {
  /** 与工具 args 相同的 zod 命名空间，便于 `.string().describe(...)` */
  static readonly schema = z

  /**
   * 声明一个插件工具
   *
   * @param input.description - 模型可见说明
   * @param input.args - zod 字段形状
   * @param input.execute - 执行体
   * @returns 原样返回定义对象，供 Hooks.tool 挂载
   */
  static define<Args extends z.ZodRawShape>(input: {
    description: string
    args: Args
    execute(args: z.infer<z.ZodObject<Args>>, context: ToolContext): Promise<string>
  }) {
    return input
  }
}

export type ToolDefinition = ReturnType<typeof PluginTool.define>
