import { produce } from "immer"
import type { Message, Part } from "../../shared/sdk/client"
import type { FileDiff } from "../../shared/sdk/client"

export type GlobalSyncSessionRow = {
  id: string
  title?: string
  parentID?: string
  projectID?: string
  directory?: string
  summary?: { files?: number }
  revert?: { messageID?: string }
  time?: { archived?: number }
  [k: string]: unknown
}

export type PermissionRequestRow = {
  id: string
  sessionID: string
  tool?: unknown
  files?: unknown
  messageID?: string
  [k: string]: unknown
}

/** GlobalSync.child 返回的 store 形状（与 agentrt 前端一致的最小子集） */
export interface GlobalSyncChildState {
  path: { directory: string }
  project: string
  status: "loading" | "ready"
  session: GlobalSyncSessionRow[]
  message: Record<string, Message[] | undefined>
  part: Record<string, Part[] | undefined>
  session_diff: Record<string, FileDiff[] | undefined>
  todo: Record<string, unknown[] | undefined>
    permission: Record<string, PermissionRequestRow[] | undefined>
  session_status: Record<string, { type: string } | undefined>
  workspace_file_tick?: Record<string, number>
  config?: { share?: string }
  limit: number
  provider: {
    all: Array<{ id: string; models: Record<string, { limit?: { context?: number } }> }>
  }
}

export type GlobalSyncSetter = (...args: unknown[]) => void

export function createGlobalSyncSetter(state: GlobalSyncChildState): GlobalSyncSetter {
  return (...args: unknown[]) => {
    if (args.length === 1 && typeof args[0] === "function") {
      const next = produce(state, args[0] as (d: GlobalSyncChildState) => void)
      Object.assign(state, next)
      return
    }
    if (args.length === 2 && args[0] === "session") {
      const v = args[1]
      if (typeof v === "function") {
        state.session = produce(state.session, v as (d: GlobalSyncChildState["session"]) => void)
      } else {
        state.session = v as GlobalSyncChildState["session"]
      }
      return
    }
    if (args.length === 2 && args[0] === "limit" && typeof args[1] === "function") {
      state.limit = (args[1] as (x: number) => number)(state.limit)
      return
    }
    if (args.length === 3) {
      const [a, b, c] = args as [string, string, unknown]
      if (a === "message") state.message[b] = c as Message[]
      if (a === "part") state.part[b] = c as Part[]
      if (a === "session_diff") state.session_diff[b] = c as FileDiff[]
      if (a === "todo") state.todo[b] = c as unknown[]
    }
  }
}
