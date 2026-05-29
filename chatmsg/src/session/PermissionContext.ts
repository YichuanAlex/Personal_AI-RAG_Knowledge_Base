import { computed, reactive, onUnmounted, ref, watch } from "vue"
import { inject, provide, type InjectionKey, type Ref } from "vue"
import type { PermissionRequest } from "../shared/sdk/client"
import { Encode } from "../shared/agutils/Encode"

type PermissionRespondFn = (input: {
  sessionID: string
  permissionID: string
  response: "once" | "always" | "reject"
  directory?: string
}) => void

function shouldAutoAccept(perm: PermissionRequest) {
  return perm.permission === "edit"
}

function isNonAllowRule(rule: unknown) {
  if (!rule) return false
  if (typeof rule === "string") return rule !== "allow"
  if (typeof rule === "object") return false
  if (Array.isArray(rule)) return false

  for (const action of Object.values(rule)) {
    if (action !== "allow") return true
  }

  return false
}

function hasAutoAcceptPermissionConfig(permission: unknown) {
  if (!permission) return false
  if (typeof permission === "string") return permission !== "allow"
  if (typeof permission === "object") return false
  if (Array.isArray(permission)) return false

  const config = permission as Record<string, unknown>
  if (isNonAllowRule(config.edit)) return true
  if (isNonAllowRule(config.write)) return true

  return false
}

/** PermissionContext 依赖注入：globalSDK、globalSync、params、持久化等 */
export interface PermissionContextDeps {
  globalSDK: {
    client: {
      permission: {
        respond: (input: any) => Promise<void>
        list: (input: { directory: string }) => Promise<{ data: any[] }>
      }
    }
    event: {
      listen: (fn: (e: any) => void) => () => void
    }
  }
  globalSync: {
    child: (dir: string) => [{ config: { permission: unknown } }]
  }
  /** 路由 params 中的 dir */
  paramsDir: Ref<string>
  /** 持久化适配器 */
  persist: {
    load: (key: string) => Record<string, boolean> | undefined
    save: (key: string, data: Record<string, boolean>) => void
  }
}

const permissionSymbol: InjectionKey<ReturnType<typeof createPermissionContext>> = Symbol("PermissionContext")

function createPermissionContext(deps: PermissionContextDeps) {
  const { globalSDK, globalSync, paramsDir, persist } = deps

  const permissionsEnabled = computed(() => {
    const directory = decodeURIComponent(paramsDir.value)
    if (!directory) return false
    const [store] = globalSync.child(directory)
    return hasAutoAcceptPermissionConfig(store.config.permission)
  })

  const store = reactive({
    autoAcceptEdits: (persist.load("permission.v3") ?? {}) as Record<string, boolean>,
  })

  // 持久化 watch
  watch(
    () => store.autoAcceptEdits,
    (val) => {
      persist.save("permission.v3", val)
    },
    { deep: true },
  )

  const ready = ref(true)

  const MAX_RESPONDED = 1000
  const RESPONDED_TTL_MS = 60 * 60 * 1000
  const responded = new Map<string, number>()

  function pruneResponded(now: number) {
    for (const [id, ts] of responded) {
      if (now - ts < RESPONDED_TTL_MS) break
      responded.delete(id)
    }

    for (const id of responded.keys()) {
      if (responded.size <= MAX_RESPONDED) break
      responded.delete(id)
    }
  }

  const respond: PermissionRespondFn = (input) => {
    globalSDK.client.permission.respond(input).catch(() => {
      responded.delete(input.permissionID)
    })
  }

  function respondOnce(permission: PermissionRequest, directory?: string) {
    const now = Date.now()
    const hit = responded.has(permission.id)
    responded.delete(permission.id)
    responded.set(permission.id, now)
    pruneResponded(now)
    if (hit) return
    respond({
      sessionID: permission.sessionID,
      permissionID: permission.id,
      response: "once",
      directory,
    })
  }

  function acceptKey(sessionID: string, directory?: string) {
    if (!directory) return sessionID
    return `${Encode.base64Encode(directory)}/${sessionID}`
  }

  function isAutoAccepting(sessionID: string, directory?: string) {
    const key = acceptKey(sessionID, directory)
    return store.autoAcceptEdits[key] ?? store.autoAcceptEdits[sessionID] ?? false
  }

  const unsubscribe = globalSDK.event.listen((e: any) => {
    const event = e.details
    if (event?.type !== "permission.asked") return

    const perm = event.properties
    if (!isAutoAccepting(perm.sessionID, e.name)) return
    if (!shouldAutoAccept(perm)) return

    respondOnce(perm, e.name)
  })
  onUnmounted(unsubscribe)

  function enable(sessionID: string, directory: string) {
    const key = acceptKey(sessionID, directory)
    store.autoAcceptEdits[key] = true
    delete store.autoAcceptEdits[sessionID]

    globalSDK.client.permission
      .list({ directory })
      .then((x) => {
        for (const perm of Array.isArray(x.data) ? x.data : []) {
          if (!perm?.id) continue
          if (perm.sessionID !== sessionID) continue
          if (!shouldAutoAccept(perm)) continue
          respondOnce(perm, directory)
        }
      })
      .catch(() => undefined)
  }

  function disable(sessionID: string, directory?: string) {
    const key = directory ? acceptKey(sessionID, directory) : undefined
    if (key) delete store.autoAcceptEdits[key]
    delete store.autoAcceptEdits[sessionID]
  }

  return {
    ready,
    respond,
    autoResponds(permission: PermissionRequest, directory?: string) {
      return isAutoAccepting(permission.sessionID, directory) && shouldAutoAccept(permission)
    },
    isAutoAccepting,
    toggleAutoAccept(sessionID: string, directory: string) {
      if (isAutoAccepting(sessionID, directory)) {
        disable(sessionID, directory)
        return
      }

      enable(sessionID, directory)
    },
    enableAutoAccept(sessionID: string, directory: string) {
      if (isAutoAccepting(sessionID, directory)) return
      enable(sessionID, directory)
    },
    disableAutoAccept(sessionID: string, directory?: string) {
      disable(sessionID, directory)
    },
    permissionsEnabled,
  }
}

/**
 * 权限上下文门面（Vue 版）
 *
 * 核心功能：
 * - `PermissionContext.provide(deps)` 注入权限状态与操作
 * - `PermissionContext.use()` 在子组件内读取权限 API
 */
export class PermissionContext {
  /** 在 setup() 中调用：provide 权限上下文 */
  static provide(deps: PermissionContextDeps) {
    const ctx = createPermissionContext(deps)
    provide(permissionSymbol, ctx)
    return ctx
  }

  /** 必须在 Provider 内调用 */
  static use() {
    const value = inject(permissionSymbol)
    if (!value) throw new Error("PermissionContext context must be used within a context provider")
    return value
  }
}