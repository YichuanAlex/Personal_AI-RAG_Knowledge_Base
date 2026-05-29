import { computed } from "vue"
import type { Draft } from "immer"
import { SimpleContext } from "../runtime/context/SimpleContext"
import type { FileSelection } from "../shared/types/file-workspace"
import { Persist } from "../shared/utils/Persist"
import { Encode } from "../shared/agutils/Encode"
import { SessionRouteId } from "../session/SessionRouteId"
import { useSessionRouteParams } from "../session/SessionRouteParams"

interface PartBase {
  start: number
  end: number
}

export interface TextPart extends PartBase {
  type: "text"
  content: string
}

export interface FileAttachmentPart extends PartBase {
  type: "file"
  path: string
  /** 可选：从消息 part 还原时的原文片段 */
  content?: string
  selection?: FileSelection
}

export interface AgentPart extends PartBase {
  type: "agent"
  name: string
  content: string
}

export interface ImageAttachmentPart {
  type: "image"
  id: string
  filename: string
  mime: string
  dataUrl: string
}

export type ContentPart = TextPart | FileAttachmentPart | AgentPart | ImageAttachmentPart
export type Prompt = ContentPart[]

export type FileContextItem = {
  type: "file"
  path: string
  selection?: FileSelection
  comment?: string
  commentID?: string
  commentOrigin?: "review" | "file"
  preview?: string
}

export type ContextItem = FileContextItem

export const DEFAULT_PROMPT: Prompt = [{ type: "text", content: "", start: 0, end: 0 }]

function isSelectionEqual(a?: FileSelection, b?: FileSelection) {
  if (!a && !b) return true
  if (!a || !b) return false
  return (
    a.startLine === b.startLine && a.startChar === b.startChar && a.endLine === b.endLine && a.endChar === b.endChar
  )
}

export function isPromptEqual(promptA: Prompt, promptB: Prompt): boolean {
  if (promptA.length !== promptB.length) return false
  for (let i = 0; i < promptA.length; i++) {
    const partA = promptA[i]
    const partB = promptB[i]
    if (partA.type !== partB.type) return false
    if (partA.type === "text" && partA.content !== (partB as TextPart).content) {
      return false
    }
    if (partA.type === "file") {
      const fileA = partA as FileAttachmentPart
      const fileB = partB as FileAttachmentPart
      if (fileA.path !== fileB.path) return false
      if (!isSelectionEqual(fileA.selection, fileB.selection)) return false
    }
    if (partA.type === "agent" && partA.name !== (partB as AgentPart).name) {
      return false
    }
    if (partA.type === "image" && partA.id !== (partB as ImageAttachmentPart).id) {
      return false
    }
  }
  return true
}

function cloneSelection(selection?: FileSelection) {
  if (!selection) return undefined
  return { ...selection }
}

function clonePart(part: ContentPart): ContentPart {
  if (part.type === "text") return { ...part }
  if (part.type === "image") return { ...part }
  if (part.type === "agent") return { ...part }
  return {
    ...part,
    selection: cloneSelection(part.selection),
  }
}

function clonePrompt(prompt: Prompt): Prompt {
  return prompt.map(clonePart)
}

const WORKSPACE_KEY = "__workspace__"
const MAX_PROMPT_SESSIONS = 20

type PromptStore = {
  prompt: Prompt
  cursor?: number
  context: {
    items: (ContextItem & { key: string })[]
  }
}

function createPromptSession(dir: string, id: string | undefined) {
  const legacy = `${dir}/prompt${id ? "/" + id : ""}.v2`
  const [store, setStore] = Persist.attach(
    Persist.scoped(dir, id, "prompt", [legacy]),
    {
      prompt: clonePrompt(DEFAULT_PROMPT),
      cursor: undefined,
      context: {
        items: [],
      },
    } satisfies PromptStore,
  )

  function keyForItem(item: ContextItem) {
    if (item.type !== "file") return item.type
    const start = item.selection?.startLine
    const end = item.selection?.endLine
    const key = `${item.type}:${item.path}:${start}:${end}`

    if (item.commentID) {
      return `${key}:c=${item.commentID}`
    }

    const comment = item.comment?.trim()
    if (!comment) return key
    const digest = Encode.checksum(comment) ?? comment
    return `${key}:c=${digest.slice(0, 8)}`
  }

  return {
    ready: () => true,
    current: () => store.prompt,
    cursor: () => store.cursor,
    dirty: () => !isPromptEqual(store.prompt, DEFAULT_PROMPT),
    context: {
      items: () => store.context.items,
      add(item: ContextItem) {
        const key = keyForItem(item)
        setStore((draft: Draft<PromptStore>) => {
          if (draft.context.items.find((x) => x.key === key)) return
          draft.context.items.push({ key, ...item })
        })
      },
      remove(key: string) {
        setStore((draft: Draft<PromptStore>) => {
          draft.context.items = draft.context.items.filter((x) => x.key !== key)
        })
      },
    },
    set(prompt: Prompt, cursorPosition?: number) {
      const next = clonePrompt(prompt)
      setStore((draft: Draft<PromptStore>) => {
        draft.prompt = next
        if (cursorPosition !== undefined) draft.cursor = cursorPosition
      })
    },
    reset() {
      setStore((draft: Draft<PromptStore>) => {
        draft.prompt = clonePrompt(DEFAULT_PROMPT)
        draft.cursor = 0
      })
    },
  }
}

type PromptSession = ReturnType<typeof createPromptSession>

const promptContextCore = SimpleContext.create({
  name: "Prompt",
  gate: false,
  init: () => {
    const params = useSessionRouteParams()
    const cache = new Map<string, PromptSession>()

    const prune = () => {
      while (cache.size > MAX_PROMPT_SESSIONS) {
        const first = cache.keys().next().value
        if (!first) return
        cache.delete(first)
      }
    }

    const load = (dir: string, id: string | undefined) => {
      const key = `${dir}:${id ?? WORKSPACE_KEY}`
      const existing = cache.get(key)
      if (existing) {
        cache.delete(key)
        cache.set(key, existing)
        return existing
      }

      const value = createPromptSession(dir, id)
      cache.set(key, value)
      prune()
      return value
    }

    const session = computed(() => load(params.dir ?? "", SessionRouteId.persistedFromRoute(params.id)))

    return {
      ready: () => session.value.ready(),
      current: () => session.value.current(),
      cursor: () => session.value.cursor(),
      dirty: () => session.value.dirty(),
      context: {
        items: () => session.value.context.items(),
        add: (item: ContextItem) => session.value.context.add(item),
        remove: (key: string) => session.value.context.remove(key),
      },
      set: (prompt: Prompt, cursorPosition?: number) => session.value.set(prompt, cursorPosition),
      reset: () => session.value.reset(),
    }
  },
})

export class PromptContext {
  static Provider = promptContextCore.provider
  static use() {
    return promptContextCore.use()
  }
}
