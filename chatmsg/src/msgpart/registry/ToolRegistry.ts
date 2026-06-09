import type { Component } from "vue"

export interface ToolProps {
  input: Record<string, any>
  metadata: Record<string, any>
  tool: string
  output?: string
  status?: string
  hideDetails?: boolean
  defaultOpen?: boolean
  forceOpen?: boolean
  locked?: boolean
  /** 工具失败时的完整错误文案，悬停工具条展示 */
  errorMessage?: string
}

export type ToolComponent = Component<ToolProps>

type ToolRegistryEntry = {
  name: string
  render?: ToolComponent
}

/**
 * 工具渲染注册表
 *
 * 按工具名字符串登记自定义 Vue 组件，供 `tools/` 与 `tool` 类型 part 动态选用；
 * 未注册时回退到 `GenericTool`。
 */
export class ToolRegistry {
  private static readonly entries: Record<string, ToolRegistryEntry> = {}

  static register(input: { name: string; render?: ToolComponent }): ToolRegistryEntry {
    ToolRegistry.entries[input.name] = input
    return input
  }

  static render(name: string): ToolComponent | undefined {
    return ToolRegistry.entries[name]?.render
  }
}
