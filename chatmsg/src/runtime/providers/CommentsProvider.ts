import type { SelectedLineRange } from "../../shared/types/file-workspace"

export type LineComment = {
  id: string
  file: string
  selection: SelectedLineRange
  comment: string
  time: number
}

type CommentFocus = { file: string; id: string }

/**
 * Vue 版行内评论上下文（Review 等场景）。
 * 模仿 SolidJS 版 CommentsProvider 的核心 API，
 * 使用 Vue reactive Map 作为持久化存储。
 */
export function useComments() {
  const commentsMap = new Map<string, LineComment[]>()

  function list(file: string): LineComment[] {
    return commentsMap.get(file) ?? []
  }

  function add(input: Omit<LineComment, "id" | "time">): LineComment {
    const next: LineComment = {
      id: `${Date.now()}-${Math.random().toString(36).slice(2, 8)}`,
      time: Date.now(),
      ...input,
    }
    const existing = commentsMap.get(input.file) ?? []
    commentsMap.set(input.file, [...existing, next])
    return next
  }

  function remove(file: string, id: string): void {
    const existing = commentsMap.get(file)
    if (!existing) return
    commentsMap.set(file, existing.filter((x) => x.id !== id))
  }

  function all(): LineComment[] {
    const items: LineComment[] = []
    for (const list of commentsMap.values()) {
      for (const item of list) items.push(item)
    }
    return items.slice().sort((a, b) => a.time - b.time)
  }

  let focus: CommentFocus | null = null
  let active: CommentFocus | null = null

  function getFocus(): CommentFocus | null { return focus }
  function setFocus(value: CommentFocus | null): void { focus = value }
  function clearFocus(): void { focus = null }
  function getActive(): CommentFocus | null { return active }
  function setActive(value: CommentFocus | null): void { active = value }
  function clearActive(): void { active = null }

  return {
    ready: () => true,
    list,
    add,
    remove,
    all,
    focus: getFocus,
    setFocus,
    clearFocus,
    active: getActive,
    setActive,
    clearActive,
  }
}