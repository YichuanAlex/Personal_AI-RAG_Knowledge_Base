import { inject, provide, reactive, type InjectionKey } from "vue"
import { createGlobalSyncSetter, type GlobalSyncChildState, type GlobalSyncSetter } from "./globalSyncStore"

export interface GlobalSyncApi {
  data: { project: Array<{ id: string; worktree?: string; [k: string]: unknown }>; config?: Record<string, unknown> }
  child: (directory: string, _opts?: { bootstrap?: boolean }) => [GlobalSyncChildState, GlobalSyncSetter]
  project?: { loadSessions: (directory: string) => void | Promise<void> }
}

const defaultKey: InjectionKey<GlobalSyncApi> = Symbol("GlobalSyncContext")

const childCache = new Map<string, [GlobalSyncChildState, GlobalSyncSetter]>()

function defaultChild(directory: string): [GlobalSyncChildState, GlobalSyncSetter] {
  let row = childCache.get(directory)
  if (!row) {
    const state = reactive<GlobalSyncChildState>({
      path: { directory },
      project: "",
      status: "ready",
      session: [],
      message: {},
      part: {},
      session_diff: {},
      todo: {},
      permission: {},
      session_status: {},
      limit: 400,
      provider: { all: [] },
    })
    row = [state, createGlobalSyncSetter(state)]
    childCache.set(directory, row)
  }
  return row
}

/**
 * 清理 childCache 中指定 directory 的累积数据。
 * 先清空 reactive 大字典内容（释放 Vue 响应式追踪），再从 Map 中删除条目（释放引用）。
 * 用于 SessionPageView 卸载时防止内存泄漏。
 */
function evictChild(directory: string): void {
  const row = childCache.get(directory)
  if (!row) return
  const [state] = row
  state.message = {}
  state.part = {}
  state.session_diff = {}
  state.session_status = {}
  state.todo = {}
  state.permission = {}
  childCache.delete(directory)
}

function createFallbackApi(): GlobalSyncApi {
  return {
    data: reactive({ project: [] as GlobalSyncApi["data"]["project"] }),
    child: (directory: string, _opts?: { bootstrap?: boolean }) => defaultChild(directory),
    project: { loadSessions: () => {} },
  }
}

/**
 * 供 chatmsg 联调页等场景显式 `provide`：与无 Provider 时 `inject` 的占位实现一致，
 * 便于写入 `data.config`（GET /config），避免 TurnView 仅用空 fallback 导致 `reasoning_display` 恒为 always。
 */
export function createPlaceholderGlobalSyncApi(): GlobalSyncApi {
  return createFallbackApi()
}

/**
 * 全局同步树（占位实现：无 Provider 时返回内存中的默认 store）
 */
export class GlobalSyncContext {
  static readonly key = defaultKey

  static provide(api: GlobalSyncApi): void {
    provide(defaultKey, api)
  }

  static use(): GlobalSyncApi {
    return inject(defaultKey, createFallbackApi())
  }

  /** 清理 childCache 中指定 directory 的累积数据，防止 SessionPageView 反复挂载/卸载导致的内存泄漏 */
  static evictChild(directory: string): void {
    evictChild(directory)
  }
}
