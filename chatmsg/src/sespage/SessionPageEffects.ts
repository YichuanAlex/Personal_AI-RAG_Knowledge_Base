import { NavigationPerf } from "../shared/utils/NavigationPerf"
import { SessionApi } from "../session/SessionApi"
import { BackendUrl } from "../shared/utils/BackendUrl"
import { ArrayEquality } from "../shared/utils/ArrayEquality"
import type { SessionPageDeps, SessionPageState, SessionPageHandlers } from "./SessionPage.types"
import { createTabNormalizer, getScrollDeps as buildScrollDeps, getBackfillDeps as buildBackfillDeps } from "./SharedBuilders"
import { watch, watchEffect, effectScope, onScopeDispose, onWatcherCleanup } from "vue"
import { unref } from "vue"
import type { LocalPTY } from "../shared/types/terminal"
import { SessionRouteId } from "../session/SessionRouteId"
import { shouldSyncPickerAgentFromUserMessage } from "../session/userMessageAgentSync"

/**
 * 会话页副作用注册器
 *
 * 集中挂载 Vue `watch` / `watchEffect`，覆盖同步、标签、终端、滚动、handoff、turn 回填等。
 *
 * 核心功能：
 * - `register`：一次性注册全部 effect 分组
 * - 各 `registerXxx` 私有方法按域拆分（同步、终端、hash、handoff…）
 */
export class SessionPageEffects {
  private handlers!: SessionPageHandlers
  /** 防止 sessionLoadFallback 对同一 id 重复创建会话（避免历史会话里出现多条自动建的新会话） */
  private fallbackCreatingForId: string | undefined

  constructor(
    private deps: SessionPageDeps,
    private state: SessionPageState,
  ) {
    this.fallbackCreatingForId = undefined
  }

  
  /**
   * 向 `ctx` 注册全部副作用（页面挂载时调用一次）
   *
   * @param ctx - Solid 根上下文，用于绑定 effect 生命周期
   * @param handlers - 页面命令与 UI 处理器，供 effect 内调用
   */
  register(handlers: SessionPageHandlers): () => void {
    const scope = effectScope(true)
    scope.run(() => {
      this.handlers = handlers
      this.registerRequestResponding()
      this.registerHandoffTabs()
      this.registerDevNav()
      this.registerTitleReset()
      this.registerTitleSync()
      this.registerLastMessageAgent()
      this.registerTabActiveLoad()
      this.registerTabNormalize()
      this.registerSync()
      this.registerSessionLoadFallback()
      this.registerSyncRetry()
      this.registerTerminalAutoCreate()
      this.registerTerminalClose()
      this.registerTerminalFocus()
      this.registerMessageIdClearOnNew()
      this.registerSessionKeyReset()
      this.registerDirNewSessionWorktree()
      this.registerExpandedStatus()
      this.registerTreeReset()
      this.registerTabActiveShowAll()
      this.registerPendingDiffScroll()
      this.registerActiveTabFallback()
      this.registerSessionDiff()
      this.registerTreeDir()
      this.registerWriteFileTreeRefresh()
      this.registerUserScrolledClear()
      this.registerScrollSpyCleanup()
      this.registerResizePrompt()
      this.registerPendingMessage()
      this.registerApplyHash()
      this.registerMessageNavRetry()
      this.registerHashchange()
      this.registerKeydown()
      this.registerHandoffPrompt()
      this.registerHandoffTerminal()
      this.registerHandoffFiles()
      this.registerTurnBackfill()
      this.registerCleanup()
    })
    return () => scope.stop()
  }

  /** 滚动控制器依赖 */
  private scrollDeps(): import("../session/ScrollController").ScrollControllerDeps {
    return buildScrollDeps(this.state, () => this.scheduleTurnBackfill())
  }

  /** 调度一次轮次回填 */
  private scheduleTurnBackfill(): void {
    this.deps.turnBackfill.schedule(buildBackfillDeps(this.state))
  }

  /** 权限请求 id 变化时重置 responding 状态 */
  private registerRequestResponding(): void {
    watch(() => this.state.request()?.id, 
        () => this.state.setUi("responding", false),
        { flush: "post" })
  }

  /** 进入会话时应用 handoff 中缓存的标签页（从工作区带过来的打开文件） */
  private registerHandoffTabs(): void {
    const { normalizeTab, normalizeTabs } = createTabNormalizer(this.deps.file.tab)
    watch(() => this.state.persistedSessionId(), 
        (id, prev) => {
          if (!id) return
          if (prev) return
          const pending = this.deps.layout.handoff.tabs()
          if (!pending) return
          if (Date.now() - pending.at > 60_000) {
            this.deps.layout.handoff.clearTabs()
            return
          }
          if (pending.id !== id) return
          this.deps.layout.handoff.clearTabs()
          if (pending.dir !== (this.deps.params.dir ?? "")) return
          const from = this.state.workspaceTabs().tabs()
          if (from.all.length === 0 && !from.active) return
          const current = this.state.tabs().tabs()
          if (current.all.length > 0 || current.active) return
          const all = normalizeTabs(from.all)
          const active = from.active ? normalizeTab(from.active) : undefined
          this.state.tabs().setAll(all)
          this.state.tabs().setActive(active && all.includes(active) ? active : all[0])
          this.state.workspaceTabs().setAll([])
          this.state.workspaceTabs().setActive(undefined)
        },
        { flush: "post" })
  }

  /** 开发环境下记录导航与存储就绪标记（prompt/terminal/file/message） */
  private registerDevNav(): void {
    if (import.meta.env.DEV) {
      watch(() => [this.deps.params.dir, this.deps.params.id] as const, 
          ([dir, id], prev) => {
            if (!id) return
            NavigationPerf.navParams({ dir, from: prev?.[1], to: id })
          })
      watchEffect(() => {
        const id = SessionRouteId.persistedFromRoute(this.deps.params.id)
        if (!id) return
        if (!this.deps.prompt.ready()) return
        NavigationPerf.navMark({ dir: this.deps.params.dir, to: id, name: "storage:prompt-ready" })
      })
      watchEffect(() => {
        const id = SessionRouteId.persistedFromRoute(this.deps.params.id)
        if (!id) return
        if (!this.deps.terminal.ready()) return
        NavigationPerf.navMark({ dir: this.deps.params.dir, to: id, name: "storage:terminal-ready" })
      })
      watchEffect(() => {
        const id = SessionRouteId.persistedFromRoute(this.deps.params.id)
        if (!id) return
        if (!this.deps.file.ready()) return
        NavigationPerf.navMark({ dir: this.deps.params.dir, to: id, name: "storage:file-view-ready" })
      })
      watchEffect(() => {
        const id = SessionRouteId.persistedFromRoute(this.deps.params.id)
        if (!id) return
        if (this.deps.sync.data.message[id] === undefined) return
        NavigationPerf.navMark({ dir: this.deps.params.dir, to: id, name: "session:data-ready" })
      })
    }
  }

  /** 会话 id 变化时重置标题编辑状态 */
  private registerTitleReset(): void {
    watch(() => this.deps.params.id, 
        () =>
          this.state.setTitle({
            draft: "",
            editing: false,
            saving: false,
            menuOpen: false,
            pendingRename: false,
          }),
        { flush: "post" })
  }

  /** 将同步到的会话标题 PATCH 到 AgentRT */
  private registerTitleSync(): void {
    let lastSyncedTitleForSession: string | undefined
    watch(() => [this.state.persistedSessionId(), this.state.info()?.title] as const, 
        ([id, title]) => {
          if (!id || !title?.trim()) return
          if (lastSyncedTitleForSession === title.trim()) return
          lastSyncedTitleForSession = title.trim()
          const base = this.deps.getSessionBase()
          SessionApi.updateSessionTitle(base, id, title.trim()).catch(() => {})
        },
        { flush: "post" })
    watch(() => this.state.persistedSessionId(), 
        () => {
          lastSyncedTitleForSession = undefined
        },
        { flush: "post" })
  }

  /** 最后一条用户消息变化时同步 local 的 agent/model */
  private registerLastMessageAgent(): void {
    watch(() => this.state.lastUserMessage()?.id, 
        () => {
          const msg = this.state.lastUserMessage()
          if (!msg) return
          const getParts = (id: string) => this.deps.sync.data.part[id]
          if (
            msg.agent &&
            shouldSyncPickerAgentFromUserMessage(msg.id, msg.agent as string | { name?: string; id?: string }, getParts)
          ) {
            const agentName =
              typeof msg.agent === "string"
                ? msg.agent
                : (msg.agent as { name?: string; id?: string }).name ??
                  (msg.agent as { name?: string; id?: string }).id
            if (agentName) this.deps.local.agent.set(agentName)
          }
          if (msg.model) this.deps.local.model.set(msg.model)
        })
  }

  /** 当前激活的标签页变化时加载对应文件 */
  private registerTabActiveLoad(): void {
    watchEffect(() => {
      const active = this.state.tabs().active()
      if (!active) return
      const path = this.deps.file.pathFromTab(active)
      if (path) this.deps.file.load(path)
    })
  }

  /** 将标签列表中的 file:// 形式归一化并去重 */
  private registerTabNormalize(): void {
    const { normalizeTab, normalizeTabs } = createTabNormalizer(this.deps.file.tab)
    watchEffect(() => {
      const current = this.state.tabs().all()
      if (current.length === 0) return
      if (ArrayEquality.equals(current, normalizeTabs(current))) return
      this.state.tabs().setAll(normalizeTabs(current))
      const active = this.state.tabs().active()
      if (!active) return
      if (!active.startsWith("file://")) return
      const normalized = normalizeTab(active)
      if (active === normalized) return
      this.state.tabs().setActive(normalized)
    })
  }

  /** 当前会话 id 与 sdk.directory 变化时触发会话同步 */
  private registerSync(): void {
    watchEffect(() => {
      unref(this.deps.sdk.directory)
      const id = this.state.persistedSessionId()
      if (!id) return
      this.deps.sync.session.sync(id)
    })
  }

  /** 仅当 GET /session/:id 明确失败（sync 已打标 sessionLoadFailed）时自动创建新会话并跳转，避免误判导致正常页面抖动 */
  private registerSessionLoadFallback(): void {
    watchEffect(() => {
      const id = this.state.persistedSessionId()
      const directory = unref(this.deps.sdk.directory)
      if (!id) return
      const key = `${directory}\n${id}`
      const failed = this.deps.sync.meta.sessionLoadFailed[key]
      if (!failed) return
      if (this.fallbackCreatingForId === id) return
      this.fallbackCreatingForId = id
      // 立即清除标记，防止 effect 因 meta 再次触发而重复创建会话
      this.deps.sync.session.clearLoadFailed(id)

      const originalId = id
      this.deps.sdk.client.session
        .create()
        .then((res) => {
          const session = res.data
          if (!session) return
          const base = this.deps.getSessionBase()
          if (originalId && originalId !== session.id) {
            SessionApi.deleteSession(base, originalId).catch(() => {})
          }
          this.deps.agentBehavior?.onSessionCreated?.({
            id: session.id,
            projectID: session.projectID,
            directory: session.directory,
            title: session.title ?? "",
          })
          void this.deps.globalSync.project?.loadSessions?.(session.directory)
          this.deps.layout.handoff.setTabs(session.directory, session.id)
          const pathSegs =
            typeof window !== "undefined" ? window.location.pathname.split("/").filter(Boolean) : []
          const inMainAppWorkspace = pathSegs[0] === "mainapp"
          this.deps.navigate(
            inMainAppWorkspace ? `/mainapp/${session.id}` : `/session/${session.id}`,
          )
        })
        .catch((err) => {
          if (import.meta.env.DEV) console.warn("[SessionPageEffects] session create fallback failed", err)
          this.deps.sync.session.clearLoadFailed(id)
        })
        .finally(() => {
          this.fallbackCreatingForId = undefined
        })
    })
  }

  /** 消息未就绪且有会话信息时延迟重试同步 */
  private registerSyncRetry(): void {
    watchEffect(() => {
      const id = this.state.persistedSessionId()
      if (!id) return
      if (this.state.messagesReady()) return
      if (!this.state.info()) return
      if (this.state.info()?.time?.archived) return
      const timeout = setTimeout(() => {
        if (!this.deps.sync.data.message[id]) this.deps.sync.session.sync(id)
      }, 500)
      onWatcherCleanup(() => clearTimeout(timeout))
    })
  }

  /** 终端面板打开且尚未创建实例时自动创建第一个终端 */
  private registerTerminalAutoCreate(): void {
    watchEffect(() => {
      if (!this.state.view().terminal.opened()) {
        this.state.setUi("autoCreated", false)
        return
      }
      if (!this.deps.terminal.ready() || this.deps.terminal.all().length !== 0 || this.state.ui.autoCreated) return
      this.deps.terminal.new()
      this.state.setUi("autoCreated", true)
    })
  }

  /** 终端数量从 >0 变为 0 时关闭终端面板 */
  private registerTerminalClose(): void {
    watch(() => this.deps.terminal.all().length, 
        (count, prevCount) => {
          if (prevCount !== undefined && prevCount > 0 && count === 0) {
            if (this.state.view().terminal.opened()) this.state.view().terminal.toggle()
          }
        })
  }

  /** 激活的终端 id 变化时聚焦该终端的 textarea 或容器 */
  private registerTerminalFocus(): void {
    watch(() => this.deps.terminal.active(), 
        (activeId) => {
          if (!activeId || !this.state.view().terminal.opened()) return
          if (document.activeElement instanceof HTMLElement) document.activeElement.blur()
          const wrapper = document.getElementById(`terminal-wrapper-${activeId}`)
          const element = wrapper?.querySelector('[data-component="terminal"]') as HTMLElement
          if (!element) return
          const textarea = element.querySelector("textarea") as HTMLTextAreaElement
          if (textarea) {
            textarea.focus()
            return
          }
          element.focus()
          element.dispatchEvent(new PointerEvent("pointerdown", { bubbles: true, cancelable: true }))
        })
  }

  /** 新增用户消息时清空当前选中的 messageId */
  private registerMessageIdClearOnNew(): void {
    watch(() => this.state.visibleUserMessages().at(-1)?.id, 
        (lastId, prevLastId) => {
          if (lastId && prevLastId && lastId > prevLastId) this.state.setStore("messageId", undefined)
        },
        { flush: "post" })
  }

  /** 会话 key 变化时重置 messageId、expanded、autoCreated */
  private registerSessionKeyReset(): void {
    watch(() => this.state.sessionKey(), 
        () => {
          this.state.setStore("messageId", undefined)
          this.state.setStore("expanded", {})
          this.state.setUi("autoCreated", false)
        },
        { flush: "post" })
  }

  /** 工作区目录变化时重置 newSessionWorktree 为 main */
  private registerDirNewSessionWorktree(): void {
    watch(() => this.deps.params.dir, 
        () => {
          if (!this.deps.params.dir) return
          this.state.setStore("newSessionWorktree", "main")
        },
        { flush: "post" })
  }

  /** 根据最后一条用户消息与 status 更新 expanded 状态 */
  private registerExpandedStatus(): void {
    watchEffect(() => {
      const id = this.state.lastUserMessage()?.id
      if (!id) return
      this.state.setStore("expanded", id, this.state.status().type !== "idle")
    })
  }

  /** 会话 key 变化时重置 tree（reviewScroll、pendingDiff、activeDiff） */
  private registerTreeReset(): void {
    watch(() => this.state.sessionKey(), 
        () =>
          this.state.setTree({
            reviewScroll: undefined,
            pendingDiff: undefined,
            activeDiff: undefined,
          }),
        { flush: "post" })
  }

  /** 激活标签为文件且文件树在「变更」时自动切到「全部」 */
  private registerTabActiveShowAll(): void {
    watch(() => this.state.tabs().active(), 
        (active) => {
          if (!active) return
          if (this.deps.layout.fileTree.tab() !== "changes") return
          if (!this.deps.file.pathFromTab(active)) return
          this.handlers.showAllFiles()
        },
        { flush: "post" })
  }

  /** 有 pendingDiff 时循环尝试滚动到该 diff 位置直至成功或超时 */
  private registerPendingDiffScroll(): void {
    watchEffect(() => {
      const pending = this.state.tree.pendingDiff
      if (!pending) return
      if (!this.state.tree.reviewScroll) return
      if (!this.state.diffsReady()) return
      const attempt = (count: number): void => {
        if (this.state.tree.pendingDiff !== pending) return
        if (count > 60) {
          this.state.setTree("pendingDiff", undefined)
          return
        }
        const root = this.state.tree.reviewScroll
        if (!root) {
          requestAnimationFrame(() => attempt(count + 1))
          return
        }
        if (!this.handlers.scrollToReviewDiff(pending)) {
          requestAnimationFrame(() => attempt(count + 1))
          return
        }
        const top = this.handlers.reviewDiffTop(pending)
        if (top === undefined) {
          requestAnimationFrame(() => attempt(count + 1))
          return
        }
        if (Math.abs(root.scrollTop - top) <= 1) {
          this.state.setTree("pendingDiff", undefined)
          return
        }
        requestAnimationFrame(() => attempt(count + 1))
      }
      requestAnimationFrame(() => attempt(0))
    })
  }

  /** layout 就绪且当前无激活标签时，根据 activeTab() 回填激活标签 */
  private registerActiveTabFallback(): void {
    watchEffect(() => {
      if (!this.deps.layout.ready()) return
      if (this.state.tabs().active()) return
      if (this.state.openedTabs().length === 0 && !this.state.contextOpen()) return
      const next = this.state.activeTab()
      if (next === "empty") return
      this.state.tabs().setActive(next)
    })
  }

  /** 文件树打开且停留在「变更」标签时拉取会话 diff */
  private registerSessionDiff(): void {
    watchEffect(() => {
      const id = this.state.persistedSessionId()
      if (!id) return
      const wants = this.deps.layout.fileTree.opened() && this.deps.layout.fileTree.tab() === "changes"
      if (!wants) return
      if (this.deps.sync.data.session_diff[id] !== undefined) return
      if (this.deps.sync.status === "loading") return
      void this.deps.sync.session.diff(id)
    })
  }

  /** 文件树打开且目录变化时刷新/列出文件树 */
  private registerTreeDir(): void {
    let treeDir: string | undefined
    watchEffect(() => {
      const dir = unref(this.deps.sdk.directory)
      if (!this.deps.layout.fileTree.opened()) return
      if (this.deps.sync.status === "loading") return
      this.deps.layout.fileTree.tab()
      const refresh = treeDir !== dir
      treeDir = dir
      void (refresh ? this.deps.file.tree.refresh("") : this.deps.file.tree.list(""))
    })
  }

  /** write 增量落盘或流式 part 更新时刷新文件树 */
  private registerWriteFileTreeRefresh(): void {
    watch(
      () => {
        const id = this.state.persistedSessionId()
        if (!id) return 0
        return this.deps.sync.data.workspace_file_tick?.[id] ?? 0
      },
      (tick, prev) => {
        if (!this.deps.layout.fileTree.opened()) return
        if (this.deps.sync.status === "loading") return
        if (tick <= 0 || tick === prev) return
        void this.deps.file.tree.refresh("")
      },
    )
  }

  /** 用户未手动滚动时清空 messageId 与 hash */
  private registerUserScrolledClear(): void {
    watch(() => this.state.autoScroll.userScrolled(), 
        (scrolled) => {
          if (scrolled) return
          this.state.setStore("messageId", undefined)
          this.handlers.clearMessageHash()
        },
        { flush: "post" })
  }

  /** 会话 key 变化时取消 scrollSpy 的 requestAnimationFrame */
  private registerScrollSpyCleanup(): void {
    watch(() => this.state.sessionKey(), 
        () => {
          if (this.state.refs.scrollSpyFrame !== undefined) {
            cancelAnimationFrame(this.state.refs.scrollSpyFrame)
          }
          this.state.refs.scrollSpyFrame = undefined
        },
        { flush: "post" })
  }

  /** 监听 promptDock 高度变化，更新 promptHeight；若原本贴底则保持滚动到底 */
  private registerResizePrompt(): void {
    watchEffect((onCleanup) => {
      const dock = this.state.refs.promptDock
      if (!dock) return
      const ro = new ResizeObserver((entries) => {
        const height = entries[0]?.contentRect.height ?? 0
        const next = Math.ceil(height)
        if (next === this.state.store.promptHeight) return
        const el = this.state.refs.scroller
        const stick =
          !this.state.autoScroll.userScrolled()
          && (el ? el.scrollHeight - el.clientHeight - el.scrollTop < 10 : false)
        this.state.setStore("promptHeight", next)
        if (stick && el) {
          requestAnimationFrame(() => {
            this.state.autoScroll.followIfNeeded()
          })
        }
      })
      ro.observe(dock)
      onCleanup(() => ro.disconnect())
    })
  }

  /** 从 layout.pendingMessage 消费待滚动到的 messageID 并写入 state */
  private registerPendingMessage(): void {
    watch(
      () => this.state.sessionKey(),
      (key) => {
        if (!this.state.persistedSessionId()) return
        const messageID = this.deps.layout.pendingMessage.consume(key)
        if (!messageID) return
        this.state.setUi("pendingMessage", messageID)
      },
    )
  }

  /** 会话与消息就绪后根据 hash 滚动到对应消息 */
  private registerApplyHash(): void {
    watchEffect(() => {
      const sessionID = this.state.persistedSessionId()
      const ready = this.state.messagesReady()
      if (!sessionID || !ready) return
      requestAnimationFrame(() => this.handlers.applyHash("auto"))
    })
  }

  /** 消息就绪后若有 pendingMessage 或 hash 中的 message id，滚动到该消息 */
  private registerMessageNavRetry(): void {
    watchEffect(() => {
      const sessionID = this.state.persistedSessionId()
      const ready = this.state.messagesReady()
      if (!sessionID || !ready) return
      this.state.visibleUserMessages().length
      this.state.store.turnStart
      const targetId =
        this.state.ui.pendingMessage ??
        (() => {
          const hash = window.location.hash.slice(1)
          const match = hash.match(/^message-(.+)$/)
          return match ? match[1] : undefined
        })()
      if (!targetId) return
      if (this.state.store.messageId === targetId) return
      const msg = this.state.visibleUserMessages().find((m) => m.id === targetId)
      if (!msg) return
      if (this.state.ui.pendingMessage === targetId) this.state.setUi("pendingMessage", undefined)
      this.state.autoScroll.pause()
      requestAnimationFrame(() => this.handlers.scrollToMessage(msg, "auto"))
    })
  }

  /** 监听 hashchange，应用 hash 滚动 */
  private registerHashchange(): void {
    watchEffect(() => {
      const sessionID = this.state.persistedSessionId()
      const ready = this.state.messagesReady()
      if (!sessionID || !ready) return
      const handler = () => requestAnimationFrame(() => this.handlers.applyHash("auto"))
      window.addEventListener("hashchange", handler)
      onWatcherCleanup(() => window.removeEventListener("hashchange", handler))
    })
  }

  /** 全局 keydown 委托给 handlers.handleKeyDown */
  private registerKeydown(): void {
    watchEffect(() => {
      document.addEventListener("keydown", this.handlers.handleKeyDown)
      onWatcherCleanup(() => document.removeEventListener("keydown", this.handlers.handleKeyDown))
    })
  }

  /** 将当前 prompt 预览写入 handoff，供新会话恢复 */
  private registerHandoffPrompt(): void {
    watchEffect(() => {
      if (!this.deps.prompt.ready()) return
      const preview = this.deps.prompt
        .current()
        .map((part) => {
          if (part.type === "file") return `[file:${part.path}]`
          if (part.type === "agent") return `@${part.name}`
          if (part.type === "image") return `[image:${part.filename}]`
          return part.content
        })
        .join("")
        .trim()
      this.deps.handoff.setSessionHandoff(this.state.sessionKey(), { prompt: preview })
    })
  }

  /** 将终端标题列表写入 handoff.terminal */
  private registerHandoffTerminal(): void {
    watchEffect(() => {
      if (!this.deps.terminal.ready()) return
      this.deps.language.locale()
      const label = (pty: LocalPTY): string => {
        const title = pty.title ?? ""
        const number = pty.titleNumber
        const match = title.match(/^Terminal (\d+)$/)
        const parsed = match ? Number(match[1]) : undefined
        const isDefaultTitle =
          number != null &&
          Number.isFinite(number) &&
          number > 0 &&
          Number.isFinite(parsed) &&
          parsed === number
        if (title && !isDefaultTitle) return title
        if (number != null && Number.isFinite(number) && number > 0)
          return this.deps.language.t("terminal.title.numbered", { number })
        if (title) return title
        return this.deps.language.t("terminal.title")
      }
      this.deps.handoff.touch(
        this.deps.handoff.terminal,
        this.deps.params.dir!,
        this.deps.terminal.all().map(label),
      )
    })
  }

  /** 将当前打开的文件及选中行写入 handoff */
  private registerHandoffFiles(): void {
    watchEffect(() => {
      if (!this.deps.file.ready()) return
      this.deps.handoff.setSessionHandoff(this.state.sessionKey(), {
        files: Object.fromEntries(
          this.state
            .tabs()
            .all()
            .flatMap((tab) => {
              const path = this.deps.file.pathFromTab(tab)
              if (!path) return []
              return [[path, this.deps.file.selectedLines(path) ?? null] as const]
            }),
        ),
      })
    })
  }

  /** 会话/消息就绪时设置 turnStart 并调度轮次回填 */
  private registerTurnBackfill(): void {
    watch(() => [this.state.persistedSessionId(), this.state.messagesReady()] as const, 
        ([id, ready]) => {
          this.deps.turnBackfill.cancel()
          this.state.setStore("turnStart", 0)
          if (!id || !ready) return
          const len = this.state.visibleUserMessages().length
          const start =
            len > this.deps.turnBackfill.turnInit ? len - this.deps.turnBackfill.turnInit : 0
          this.state.setStore("turnStart", start)
          this.scheduleTurnBackfill()
        },
        { flush: "post" })
  }

  /** 卸载时取消轮次回填并取消 scrollSpy 帧 */
  private registerCleanup(): void {
    onScopeDispose(() => {
      this.deps.turnBackfill.cancel()
      if (this.state.refs.scrollSpyFrame !== undefined) {
        cancelAnimationFrame(this.state.refs.scrollSpyFrame)
      }
    })
  }
}
