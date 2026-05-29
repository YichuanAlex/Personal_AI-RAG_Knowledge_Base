import type { SessionPageDeps, SessionPageState, SessionPageHandlers } from "./SessionPage.types"
import type { CommandRegistryDeps } from "../runtime/commands/command-types"
import type { Part } from "../shared/sdk/client"
import type { FileSelection, SelectedLineRange } from "../shared/types/file-workspace"
import { ArrayUtil } from "../shared/agutils/ArrayUtil"
import { FileContextSelection } from "../shared/utils/FileContextSelection"
import { PromptParts } from "../shared/utils/PromptParts"
import { ToastArk, type ToastOptions } from "../widget/toast/ToastArk"

/**
 * 会话页命令依赖构建器（Vue）
 */
export class PageCommand {
  static build(deps: SessionPageDeps, state: SessionPageState, handlers: SessionPageHandlers): CommandRegistryDeps {
    return {
      language: deps.language as unknown as CommandRegistryDeps["language"],
      params: deps.params,
      navigate: deps.navigate,
      dialog: deps.dialog,
      tabs: () => ({
        active: state.tabs().active,
        close: state.tabs().close,
      }),
      view: state.view,
      layout: deps.layout,
      terminal: deps.terminal,
      file: deps.file,
      permission: deps.permission,
      sdk: deps.sdk as unknown as CommandRegistryDeps["sdk"],
      local: {
        agent: { move: (n: number) => deps.local.agent.move(n as 1 | -1) },
        model: { current: deps.local.model.current, variant: deps.local.model.variant },
      },
      prompt: {
        set: (parts: unknown, cursor?: number) =>
          deps.prompt.set(parts as Parameters<typeof deps.prompt.set>[0], cursor),
        reset: deps.prompt.reset,
      },
      sync: {
        data: {
          config: { share: deps.sync.data.config?.share ?? "disabled" },
          part: deps.sync.data.part as Record<string, unknown[]>,
        },
      },
      showToast: (opts) => ToastArk.showToast(opts as ToastOptions),
      activeMessage: state.activeMessage,
      setActiveMessage: (msg: unknown) =>
        handlers.setActiveMessage(msg as import("../shared/sdk").UserMessage | undefined),
      visibleUserMessages: state.visibleUserMessages,
      userMessages: state.userMessages,
      info: state.info,
      status: state.status,
      selectionFromLines: (range: unknown) => FileContextSelection.fromLines(range as SelectedLineRange),
      addSelectionToContext: (path: string, selection: unknown) =>
        handlers.addSelectionToContext(path, selection as FileSelection),
      extractPromptFromParts: (parts: unknown[], opts: { directory: string }) =>
        PromptParts.extract(parts as Part[], opts),
      findLast: <T,>(arr: T[], pred: (x: T) => boolean) => ArrayUtil.findLast(arr, pred),
      navigateMessageByOffset: handlers.navigateMessageByOffset,
      showAllFiles: handlers.showAllFiles,
      setStoreExpanded: (id: string, fn: (open: boolean | undefined) => boolean | undefined) =>
        state.setStore("expanded", id, (prev) => {
          const n = fn(prev)
          return n === undefined ? Boolean(prev) : n
        }),
      agentLayout: deps.agentLayout as CommandRegistryDeps["agentLayout"],
    }
  }
}
