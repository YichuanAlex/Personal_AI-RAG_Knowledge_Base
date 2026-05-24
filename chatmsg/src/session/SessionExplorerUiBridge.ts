import { inject, provide, type InjectionKey } from "vue"

/**
 * 由 explorer 页注入的 layout/file，避免 session 子树直接 import explorer。
 */
export type SessionExplorerUiBridgeValue = {
  /** ReturnType<typeof useLayout> */
  layout: unknown
  /** ReturnType<typeof useFile> */
  file: unknown
}

export const sessionExplorerUiBridgeKey: InjectionKey<SessionExplorerUiBridgeValue> = Symbol("SessionExplorerUiBridge")

/**
 * 会话-Explorer UI 桥接上下文（Vue 版）
 */
export class SessionExplorerUiBridge {
  static provide(value: SessionExplorerUiBridgeValue) {
    provide(sessionExplorerUiBridgeKey, value)
  }

  static use(): SessionExplorerUiBridgeValue {
    const v = inject(sessionExplorerUiBridgeKey)
    if (!v) {
      throw new Error("SessionExplorerUiBridge.use() requires SessionExplorerUiBridge.provide")
    }
    return v
  }

  static useOptional(): SessionExplorerUiBridgeValue | undefined {
    return inject(sessionExplorerUiBridgeKey, undefined)
  }
}