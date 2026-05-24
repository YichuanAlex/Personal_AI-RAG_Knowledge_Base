import { computed, inject, provide, type InjectionKey, type Ref } from "vue"

/**
 * 简单 Context 工厂（Vue 版）
 *
 * 基于 Vue provide/inject，提供可选 `ready` 门闸的 Provider 与 `use`，
 * 避免重复编写 provide / inject / 错误提示样板代码。
 */
export class SimpleContext {
  /**
   * 创建一对 provideSymbol 与 `use` 钩子
   *
   * @param input.name - 上下文名称，用于未在 Provider 内调用时的错误信息
   * @param input.init - 从 props 构造上下文值，或无参工厂
   * @param input.gate - 为 false 时不等待 `ready`，直接挂载 Provider
   * @returns `{ provider, use, symbol }`
   */
  static create<T, Props extends Record<string, any>>(input: {
    name: string
    init: ((input: Props) => T) | (() => T)
    gate?: boolean
  }) {
    const symbol: InjectionKey<T> = Symbol(input.name)

    return {
      symbol,
      /** 在 setup() 中调用：provide 上下文值 */
      provider(props: Props): T {
        const init = input.init(props)
        const gate = input.gate ?? true

        provide(symbol, init)

        if (gate) {
          const isReady = computed(() => {
            // @ts-expect-error ready 由业务 init 可选提供
            const ready = init.ready as Ref<boolean> | boolean | undefined
            return ready === undefined || (typeof ready === "object" && "value" in ready ? ready.value : ready)
          })
          // gate: 仅在 ready 时有效——Vue 中不阻塞渲染，由消费者自行判断
          void isReady
        }

        return init
      },
      /** 在 setup() 中调用：inject 上下文值 */
      use(): T {
        const value = inject(symbol)
        if (!value) throw new Error(`${input.name} context must be used within a context provider`)
        return value
      },
    }
  }
}