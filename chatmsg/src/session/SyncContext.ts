import { computed, reactive, unref } from "vue"
import { produce } from "immer"
import { Binary } from "../shared/agutils/Binary"
import { Retry } from "../shared/agutils/Retry"
import { SimpleContext } from "../runtime/context/SimpleContext"
import { GlobalSyncContext } from "../runtime/sync/GlobalSyncContext"
import { useSDK } from "../runtime/sdk/SdkContext"
import type { Message, Part } from "../shared/sdk/client"
import type { GlobalSyncChildState, GlobalSyncSetter } from "../runtime/sync/globalSyncStore"

const keyFor = (directory: string, id: string) => `${directory}\n${id}`

const cmp = (a: string, b: string) => (a < b ? -1 : a > b ? 1 : 0)

const syncContextCore = SimpleContext.create({
  name: "Sync",
  init: () => {
    const globalSync = GlobalSyncContext.use()
    const sdk = useSDK()

    const current = computed(() => globalSync.child(unref(sdk.directory)))
    const absolute = (path: string) => (current.value[0].path.directory + "/" + path).replace("//", "/")
    const chunk = 400
    const inflight = new Map<string, Promise<void>>()
    const inflightDiff = new Map<string, Promise<void>>()
    const inflightTodo = new Map<string, Promise<void>>()
    const meta = reactive({
      limit: {} as Record<string, number>,
      complete: {} as Record<string, boolean>,
      loading: {} as Record<string, boolean>,
      sessionLoadFailed: {} as Record<string, boolean>,
    })

    const setMeta = (field: keyof typeof meta, key: string, value: boolean | number) => {
      ;(meta[field] as Record<string, boolean | number>)[key] = value
    }

    const getSession = (sessionID: string) => {
      const store = current.value[0]
      const match = Binary.search(store.session, sessionID, (s) => s.id)
      if (match.found) return store.session[match.index]
      return undefined
    }

    const limitFor = (count: number) => {
      if (count <= chunk) return chunk
      return Math.ceil(count / chunk) * chunk
    }

    const loadMessages = async (input: {
      directory: string
      client: (typeof sdk)["client"]
      setStore: GlobalSyncSetter
      sessionID: string
      limit: number
    }) => {
      const key = keyFor(input.directory, input.sessionID)
      if (meta.loading[key]) return

      setMeta("loading", key, true)
      await Retry.run(() => input.client.session.messages({ sessionID: input.sessionID, limit: input.limit }))
        .then((messages) => {
          const raw = Array.isArray(messages.data) ? messages.data : []
          const items = raw.filter((x: { info?: { id?: string } }) => !!x?.info?.id)
          const next = items
            .map((x: { info: Message }) => x.info)
            .filter((m: Message) => !!m?.id)
            .sort((a: Message, b: Message) => cmp(a.id, b.id))

          if (import.meta.env.DEV) {
            console.debug("[sync.loadMessages]", {
              sessionID: input.sessionID,
              limit: input.limit,
              receivedCount: raw.length,
              filteredCount: next.length,
              isComplete: next.length < input.limit,
            })
          }

          input.setStore("message", input.sessionID, next)

          for (const message of items as Array<{ info: Message; parts: Part[] }>) {
            input.setStore(
              "part",
              message.info.id,
              message.parts.filter((p) => !!p?.id).sort((a, b) => cmp(a.id, b.id)),
            )
          }

          setMeta("limit", key, input.limit)
          setMeta("complete", key, next.length < input.limit)
        })
        .catch((err: unknown) => {
          if (import.meta.env.DEV) {
            console.error("[sync.loadMessages] failed", {
              sessionID: input.sessionID,
              limit: input.limit,
              error: err,
            })
          }
          throw err
        })
        .finally(() => {
          setMeta("loading", key, false)
        })
    }

    return {
      get data() {
        return current.value[0]
      },
      get set(): GlobalSyncSetter {
        return current.value[1]
      },
      get status() {
        return current.value[0].status
      },
      get ready() {
        return current.value[0].status !== "loading"
      },
      get project() {
        const store = current.value[0]
        const match = Binary.search(globalSync.data.project, store.project, (p) => p.id)
        if (match.found) return globalSync.data.project[match.index]
        return undefined
      },
      session: {
        get: getSession,
        addOptimisticMessage(input: {
          sessionID: string
          messageID: string
          parts: Part[]
          agent: string
          model: { providerID: string; modelID: string }
        }) {
          const message: Message = {
            id: input.messageID,
            sessionID: input.sessionID,
            role: "user",
            time: { created: Date.now() },
            agent: input.agent,
            model: input.model,
          }
          current.value[1](
            produce((draft: GlobalSyncChildState) => {
              const messages = draft.message[input.sessionID]
              if (!messages) {
                draft.message[input.sessionID] = [message]
              } else {
                const result = Binary.search(messages, input.messageID, (m) => m.id)
                messages.splice(result.index, 0, message)
              }
              draft.part[input.messageID] = input.parts.filter((p) => !!p?.id).sort((a, b) => cmp(a.id, b.id))
            }),
          )
        },
        async sync(sessionID: string) {
          const directory = unref(sdk.directory)
          const client = sdk.client
          const [store, setStore] = globalSync.child(directory)
          const key = keyFor(directory, sessionID)
          const hasSession = (() => {
            const match = Binary.search(store.session, sessionID, (s) => s.id)
            return match.found
          })()

          const hasMessages = store.message[sessionID] !== undefined
          const hydrated = meta.limit[key] !== undefined
          const messageCount = store.message[sessionID]?.length ?? 0
          const isComplete = meta.complete[key] === true
          if (import.meta.env.DEV) {
            console.debug("[sync.session.sync]", {
              sessionID,
              hasSession,
              hasMessages,
              hydrated,
              messageCount,
              isComplete,
              willSkip: hasSession && hasMessages && hydrated && (messageCount > 0 || isComplete),
            })
          }
          if (hasSession && hasMessages && hydrated && (messageCount > 0 || isComplete)) return
          const pending = inflight.get(key)
          if (pending) return pending

          const count = messageCount
          const limit = hydrated ? (meta.limit[key] ?? chunk) : limitFor(count)

          const sessionReq = Retry.run(() => client.session.get({ sessionID }))
            .then((session) => {
              const data = session.data as { id: string } | undefined
              if (!data) return
              setStore(
                "session",
                produce((draft) => {
                  const match = Binary.search(draft, sessionID, (s: { id: string }) => s.id)
                  if (match.found) {
                    draft[match.index] = data
                    return
                  }
                  draft.splice(match.index, 0, data)
                }),
              )
            })
            .catch(() => {
              setMeta("sessionLoadFailed", key, true)
            })

          const messagesReq =
            hasMessages && hydrated && messageCount > 0
              ? Promise.resolve()
              : loadMessages({
                  directory,
                  client,
                  setStore,
                  sessionID,
                  limit,
                })

          const promise = Promise.all([sessionReq, messagesReq])
            .then(() => {})
            .finally(() => {
              inflight.delete(key)
            })

          inflight.set(key, promise)
          return promise
        },
        async diff(sessionID: string) {
          const directory = unref(sdk.directory)
          const client = sdk.client
          const [store, setStore] = globalSync.child(directory)
          if (store.session_diff[sessionID] !== undefined) return

          const key = keyFor(directory, sessionID)
          const pending = inflightDiff.get(key)
          if (pending) return pending

          const promise = Retry.run(() => client.session.diff({ sessionID }))
            .then((diff) => {
              setStore("session_diff", sessionID, Array.isArray(diff.data) ? diff.data : [])
            })
            .finally(() => {
              inflightDiff.delete(key)
            })

          inflightDiff.set(key, promise)
          return promise
        },
        async todo(sessionID: string) {
          const directory = unref(sdk.directory)
          const client = sdk.client
          const [store, setStore] = globalSync.child(directory)
          if (store.todo[sessionID] !== undefined) return

          const key = keyFor(directory, sessionID)
          const pending = inflightTodo.get(key)
          if (pending) return pending

          const promise = Retry.run(() => client.session.todo({ sessionID }))
            .then((todo) => {
              setStore("todo", sessionID, Array.isArray(todo.data) ? todo.data : [])
            })
            .finally(() => {
              inflightTodo.delete(key)
            })

          inflightTodo.set(key, promise)
          return promise
        },
        history: {
          more(sessionID: string) {
            const store = current.value[0]
            const key = keyFor(unref(sdk.directory), sessionID)
            if (store.message[sessionID] === undefined) return false
            if (meta.limit[key] === undefined) return false
            if (meta.complete[key]) return false
            return true
          },
          loading(sessionID: string) {
            const key = keyFor(unref(sdk.directory), sessionID)
            return meta.loading[key] ?? false
          },
          async loadMore(sessionID: string, count = chunk) {
            const directory = unref(sdk.directory)
            const client = sdk.client
            const [, setStore] = globalSync.child(directory)
            const key = keyFor(directory, sessionID)
            if (meta.loading[key]) return
            if (meta.complete[key]) return

            const currentLimit = meta.limit[key] ?? chunk
            await loadMessages({
              directory,
              client,
              setStore,
              sessionID,
              limit: currentLimit + count,
            })
          },
        },
        fetch: async (count = 10) => {
          const directory = unref(sdk.directory)
          const client = sdk.client
          const [store, setStore] = globalSync.child(directory)
          setStore("limit", (x: number) => x + count)
          await client.session.list().then((x) => {
            const raw = Array.isArray(x.data) ? x.data : []
            const sessions = raw
              .filter((s: { id?: string }) => !!s?.id)
              .sort((a: { id: string }, b: { id: string }) => cmp(a.id, b.id))
              .slice(0, store.limit)
            setStore("session", sessions)
          })
        },
        more: () => current.value[0].session.length >= current.value[0].limit,
        archive: async (sessionID: string) => {
          const directory = unref(sdk.directory)
          const client = sdk.client
          const [, setStore] = globalSync.child(directory)
          await client.session.update({ sessionID, time: { archived: Date.now() } })
          setStore(
            produce((draft: GlobalSyncChildState) => {
              const match = Binary.search(draft.session, sessionID, (s) => s.id)
              if (match.found) draft.session.splice(match.index, 1)
            }),
          )
        },
        clearLoadFailed(sessionID: string) {
          setMeta("sessionLoadFailed", keyFor(unref(sdk.directory), sessionID), false)
        },
      },
      absolute,
      get meta() {
        return meta
      },
      get directory() {
        return current.value[0].path.directory
      },
    }
  },
})

export class SyncContext {
  static Provider = syncContextCore.provider
  static use = syncContextCore.use
}
