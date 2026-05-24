import { SimpleContext } from "../../runtime/context/SimpleContext"

/**
 * 渲染子树内 Context 工厂入口（Vue 版）
 */
export class RenderCtxHelp {
  static createSimpleContext<T, Props extends Record<string, any>>(input: {
    name: string
    init: ((input: Props) => T) | (() => T)
    gate?: boolean
  }) {
    return SimpleContext.create(input)
  }
}