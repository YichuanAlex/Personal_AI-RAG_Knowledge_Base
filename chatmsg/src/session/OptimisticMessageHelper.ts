import type { Message, Part } from "../shared/sdk/client"
/** Vue 版 SetStoreFunction：修改 reactive 对象的回调 */
type VueSetStoreFunction<T> = (fn: (draft: T) => void) => void

/** 乐观消息依赖：sessionID、content、directory、model/agent、syncSet、globalSyncChild、identifierAscending、binarySearch */
export interface OptimisticMessageDeps {
  sessionID: string
  content: string
  directory: string
  projectDirectory: string
  agentName: string
  modelID: string
  providerID: string
  syncSet: (fn: (draft: { message: Record<string, Message[]>; part: Record<string, Part[]> }) => void) => void
  globalSyncChild: (dir: string) => [unknown, VueSetStoreFunction<unknown>]
  identifierAscending: (tag: string) => string
  binarySearch: <T>(arr: T[], id: string, key: (m: T) => string) => { index: number; found: boolean }
}

/**
 * 构建并写入一条乐观的助手消息到 sync / globalSync。
 */
export class OptimisticMessageHelper {
  addAssistantMessage(deps: OptimisticMessageDeps): void {
    const messageID = deps.identifierAscending("message")
    const textPart = {
      id: deps.identifierAscending("part"),
      type: "text" as const,
      text: deps.content,
    }
    const optimisticParts = [
      { ...textPart, sessionID: deps.sessionID, messageID },
    ] as unknown as Part[]

    const optimisticMessage: Message = {
      id: messageID,
      sessionID: deps.sessionID,
      role: "assistant",
      time: { created: Date.now() },
      parentID: "",
      agent: deps.agentName,
      modelID: deps.modelID,
      providerID: deps.providerID,
      mode: "primary",
      path: { cwd: deps.directory || deps.projectDirectory, root: deps.directory || deps.projectDirectory },
      tokens: { input: 0, output: 0, reasoning: 0, cache: { read: 0, write: 0 } },
      cost: 0,
    }

    const sessionDirectory = deps.directory || deps.projectDirectory
    if (sessionDirectory === deps.projectDirectory) {
      deps.syncSet((draft: { message: Record<string, Message[]>; part: Record<string, Part[]> }) => {
        const messages = draft.message[deps.sessionID]
        if (!messages) {
          draft.message[deps.sessionID] = [optimisticMessage]
        } else {
          const result = deps.binarySearch(messages, messageID, (m) => m.id)
          messages.splice(result.index, 0, optimisticMessage)
        }
        draft.part[messageID] = optimisticParts
          .filter((p) => !!p?.id)
          .slice()
          .sort((a, b) => (a.id < b.id ? -1 : a.id > b.id ? 1 : 0))
      })
      return
    }

    const setStore = deps.globalSyncChild(sessionDirectory)[1] as (
      fn: (draft: import("../runtime/sync/globalSyncStore").GlobalSyncChildState) => void,
    ) => void
    setStore((draft) => {
      const messages = draft.message[deps.sessionID]
      if (!messages) {
        draft.message[deps.sessionID] = [optimisticMessage]
      } else {
        const result = deps.binarySearch(messages, messageID, (m) => m.id)
        messages.splice(result.index, 0, optimisticMessage)
      }
      draft.part[messageID] = optimisticParts
        .filter((p) => !!p?.id)
        .slice()
        .sort((a, b) => (a.id < b.id ? -1 : a.id > b.id ? 1 : 0))
    })
  }
}
