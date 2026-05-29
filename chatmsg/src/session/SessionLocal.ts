import type { Session } from "../shared/sdk/client"

type SessionRoot = {
  session: Session[]
}

export class SessionLocal {
  static renameSessionLocal<T extends SessionRoot>(draft: T, id: string, title: string): void {
    const index = draft.session.findIndex((s) => s.id === id)
    if (index === -1) return
    draft.session[index].title = title
  }

  static deleteSessionLocal<T extends SessionRoot>(draft: T, id: string): void {
    const removed = new Set<string>([id])
    const byParent = new Map<string, string[]>()

    for (const item of draft.session) {
      const parentID = item.parentID
      if (!parentID) continue
      const existing = byParent.get(parentID)
      if (existing) {
        existing.push(item.id)
        continue
      }
      byParent.set(parentID, [item.id])
    }

    const stack = [id]
    while (stack.length) {
      const parentID = stack.pop()
      if (!parentID) continue
      const children = byParent.get(parentID)
      if (!children) continue
      for (const child of children) {
        if (removed.has(child)) continue
        removed.add(child)
        stack.push(child)
      }
    }

    draft.session = draft.session.filter((s) => !removed.has(s.id))
  }

  static nextSessionAfterDelete(sessions: Session[], id: string): Session | undefined {
    const roots = sessions.filter((session) => !session.parentID && !session.time?.archived)
    const index = roots.findIndex((session) => session.id === id)
    if (index === -1) return undefined
    return roots[index + 1] ?? roots[index - 1]
  }
}
