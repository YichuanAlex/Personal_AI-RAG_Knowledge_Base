/** 底部工具栏下拉互斥 — 同时只展开一个 */
export type PromptFooterDropdownId =
  | "agent"
  | "model"
  | "skill"
  | "connector"
  | "datasource"

type Listener = (activeId: PromptFooterDropdownId | null) => void

let activeId: PromptFooterDropdownId | null = null
const listeners = new Set<Listener>()

export function getActivePromptFooterDropdownId(): PromptFooterDropdownId | null {
  return activeId
}

export function notifyPromptFooterDropdownOpen(id: PromptFooterDropdownId | null): void {
  activeId = id
  for (const listener of listeners) {
    listener(activeId)
  }
}

export function subscribePromptFooterDropdown(listener: Listener): () => void {
  listeners.add(listener)
  return () => listeners.delete(listener)
}

/** 订阅互斥关闭；组件卸载时调用返回的 cleanup */
export function bindPromptFooterDropdown(
  ownerId: PromptFooterDropdownId,
  setOpen: (open: boolean) => void,
): () => void {
  const unsub = subscribePromptFooterDropdown((nextId) => {
    if (nextId !== ownerId) {
      setOpen(false)
    }
  })
  return () => {
    unsub()
    if (activeId === ownerId) {
      notifyPromptFooterDropdownOpen(null)
    }
    setOpen(false)
  }
}

export function openExclusivePromptFooterDropdown(ownerId: PromptFooterDropdownId): void {
  notifyPromptFooterDropdownOpen(ownerId)
}

export function closeExclusivePromptFooterDropdown(
  ownerId: PromptFooterDropdownId,
  setOpen: (open: boolean) => void,
): void {
  setOpen(false)
  if (activeId === ownerId) {
    notifyPromptFooterDropdownOpen(null)
  }
}

