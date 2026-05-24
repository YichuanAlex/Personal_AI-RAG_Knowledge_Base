import type { Plugin } from "./index"
import { PluginTool } from "./PluginTool"

/**
 * 示例插件
 *
 * 演示如何在插件中注册一个最小自定义工具，供本地开发与文档参考。
 *
 * 核心功能：
 * - 导出可挂载的 Plugin 函数（plugin）
 */
export class ExamplePlugin {
  /** 演示用插件入口，注册 `mytool` */
  static readonly plugin: Plugin = async (ctx) => {
    return {
      tool: {
        mytool: PluginTool.define({
          description: "This is a custom tool",
          args: {
            foo: PluginTool.schema.string().describe("foo"),
          },
          async execute(args) {
            return `Hello ${args.foo}!`
          },
        }),
      },
    }
  }
}
