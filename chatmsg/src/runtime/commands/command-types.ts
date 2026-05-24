
/** 命令注册依赖占位（供 PageCommand.build） */
export interface CommandRegistryDeps {
  language: { t: (k: string) => string }
  params: Readonly<{ id?: string; dir?: string }>
  navigate: (path: string) => void
  dialog: { active?: boolean; show: (fn: () => unknown) => void; close: () => void }
  tabs: () => { active: () => string | undefined; close: (id: string) => void }
  view: () => unknown
  layout: unknown
  terminal: unknown
  file: unknown
  permission: unknown
  sdk: unknown
  local: unknown
  prompt: { set: (parts: unknown, cursor?: number) => void; reset: () => void }
  sync: { data: { config: { share: string }; part: Record<string, unknown[]> } }
  showToast: (opts: { title: string; description?: string; variant?: string }) => void
  activeMessage: () => unknown
  setActiveMessage: (msg: unknown) => void
  visibleUserMessages: () => unknown[]
  userMessages: () => unknown[]
  info: () => unknown
  status: () => unknown
  selectionFromLines: (range: unknown) => unknown
  addSelectionToContext: (path: string, selection: unknown) => void
  extractPromptFromParts: (parts: unknown[], opts: { directory: string }) => unknown
  findLast: <T>(arr: T[], pred: (x: T) => boolean) => T | undefined
  navigateMessageByOffset: (n: number) => void
  showAllFiles: () => void
  setStoreExpanded: (id: string, fn: (open: boolean | undefined) => boolean | undefined) => void
  agentLayout: unknown
}
