import type { Ref } from "vue"
import type { SessionPageDeps } from "../sespage/SessionPage.types"
import type { LocalShape } from "../runtime/providers/LocalProvider"
import type { Component } from "vue"
import { PageSingletons } from "../sespage/PageSingletons"
import { PromptContext } from "../prompt/PromptContext"
import { ZhDictionary } from "../runtime/i18n/ZhDictionary"
import type { LanguageShape } from "../runtime/i18n/LanguageContext"
import { createPlaceholderGlobalSyncApi } from "../runtime/sync/GlobalSyncContext"
import type { SessionDataContextProviderProps } from "../session/SessionDataContext"
import type { UiI18nParams } from "../shared/types/i18n"

export type DataStore = SessionDataContextProviderProps["data"]

/** i18n 翻译函数签名 */
export type TranslateFn = (key: string, params?: UiI18nParams) => string

/** 默认 i18n：先查用户 dict，再查 ZhDictionary，最后 fallback 到 key */
export function createEmbeddedI18n(
  userDict?: Record<string, string>,
): TranslateFn & { locale: () => string } {
  const t = (key: string, p?: UiI18nParams): string => {
    let value = userDict?.[key]
    if (!value) value = ZhDictionary.dict[key]
    if (!value) return key
    if (p) {
      for (const [k, v] of Object.entries(p)) {
        if (v !== undefined) value = value.replace(`{{${k}}}`, String(v))
      }
    }
    return value
  }
  return Object.assign(t, { locale: () => "zh-CN" })
}

/** buildSessionPageDeps 的可选覆盖 */
export interface BuildSessionPageDepsOptions {
  /** 自定义导航（默认 window.location.href） */
  navigate?: (path: string) => void
  /** 自定义 API 基路径获取（默认 () => ""） */
  getSessionBase?: () => string
  /** 自定义 i18n 字典（追加到 ZhDictionary） */
  i18nDict?: Record<string, string>
  /** 占位会话场景：提交前先创建 session */
  preparePromptSubmit?: (text: string) => Promise<boolean | void>
  /** 返回 true 时 abortSession 直接返回 */
  skipPromptAbort?: () => boolean
  onSessionAbort?: (info: { sessionId: string }) => void
  /** 无会话时的欢迎视图组件（默认用内置极简占位） */
  newSessionView?: Component
  /** 发送前改写文本（宿主可选注入） */
  transformBeforeSubmit?: (rawText: string) => string | Promise<string>
  /** 将输入框 DOM 序列化为提交用纯文本 */
  serializePromptForSubmit?: (inputEl: HTMLDivElement) => string
  /** 嵌入场景传入真实 dialog（分享弹窗等）；缺省为 noop */
  dialog?: import("../widget/dialog/Dialog").DialogApi
  /** 提交时解析运行 agent（群会商用 coordinator），不驱动底部 picker 展示 */
  resolvePromptSubmitAgent?: (baseAgent: string) => string | Promise<string>
}

/**
 * 纯工厂函数：从 minimal 入参构建完整 SessionPageDeps。
 *
 * 内部使用 PageSingletons（滚动、拖拽、回填等）+ 大量 stub（文件树、终端等关闭），
 * 适合「只有一个对话列」的嵌入场景，不走 AgentRT 完整页面壳。
 */
export function buildSessionPageDeps(
  store: DataStore,
  params: { id?: string; dir?: string },
  agentModel: {
    agent: Ref<string>
    model: Ref<{ modelID: string; providerID: string }>
  },
  options?: BuildSessionPageDepsOptions,
): SessionPageDeps {
  const s = PageSingletons.get()
  const noop = () => {}
  const noopAsync = async () => {}

  const local: LocalShape = {
    agent: {
      current: () => ({ name: agentModel.agent.value }),
      set: (v: unknown) => {
        const name = typeof v === "string" ? v : (v as { name?: string })?.name
        if (name != null && name !== "") agentModel.agent.value = name
      },
      move: () => {},
    },
    model: {
      current: () => ({
        id: agentModel.model.value.modelID,
        provider: { id: agentModel.model.value.providerID },
      }),
      set: (v: unknown) => {
        const o = v as { id?: string; provider?: { id?: string } }
        if (o?.id != null && o.provider?.id != null) {
          agentModel.model.value = { modelID: o.id, providerID: o.provider.id }
        }
      },
      variant: () => undefined,
    },
  }

  const tabsFn = () => ({
    all: () => [] as string[],
    active: () => undefined as string | undefined,
    setAll: noop,
    setActive: noop,
    open: noop,
    close: noop,
    move: noop,
  })

  const embeddedT = createEmbeddedI18n(options?.i18nDict)
  /** SessionTitleBar / Prompt 等依赖 `deps.language.t`，不能只塞 callable（Vue 会收到 Function 而非 `{ t }`） */
  const language = {
    t: embeddedT,
    locale: embeddedT.locale,
  } satisfies LanguageShape as SessionPageDeps["language"]

  return {
    language,
    params,
    navigate: options?.navigate ?? ((path: string) => { window.location.href = path }),
    dialog: options?.dialog ?? ({ show: noop as () => void, active: false, close: noop } as unknown as SessionPageDeps["dialog"]),
    layout: {
      ready: () => true,
      tabs: tabsFn,
      view: () => ({
        terminal: { opened: () => false, open: noop, toggle: noop, close: noop },
        review: { open: () => undefined, setOpen: noop },
        setScroll: noop,
        scroll: () => undefined,
      }),
      fileTree: { opened: () => false, tab: () => "all" as const, setTab: noop },
      session: { width: () => 0, resize: noop },
      projects: { list: () => [] as Array<{ worktree: string; sandboxes?: string[] }>, open: noop },
      handoff: { tabs: () => undefined, clearTabs: noop, setTabs: noop },
      pendingMessage: { consume: () => undefined },
    } as unknown as SessionPageDeps["layout"],
    terminal: { ready: () => false, all: () => [], active: () => undefined, new: noop } as unknown as SessionPageDeps["terminal"],
    file: {
      ready: () => false, get: () => undefined, load: noop, tab: () => "",
      pathFromTab: () => undefined, selectedLines: () => undefined,
      tree: { refresh: noopAsync, list: noopAsync },
    } as unknown as SessionPageDeps["file"],
    permission: { data: {}, respond: noopAsync } as unknown as SessionPageDeps["permission"],
    sdk: {
      directory: params.dir,
      client: {
        session: {
          create: noopAsync as unknown as SessionPageDeps["sdk"]["client"]["session"]["create"],
          update: noopAsync,
          delete: noopAsync as unknown as SessionPageDeps["sdk"]["client"]["session"]["delete"],
          list: noopAsync as unknown as SessionPageDeps["sdk"]["client"]["session"]["list"],
          diff: noopAsync as unknown as SessionPageDeps["sdk"]["client"]["session"]["diff"],
          todo: noopAsync as unknown as SessionPageDeps["sdk"]["client"]["session"]["todo"],
        },
        permission: { respond: noopAsync },
      },
    } as unknown as SessionPageDeps["sdk"],
    local,
    prompt: PromptContext.Provider({}),
    sync: {
      data: store,
      status: "ready",
      session: {
        get: (id: string) => (store.session as Array<{ id: string }>).find((x) => x.id === id),
        sync: noopAsync,
        diff: noopAsync,
        todo: noopAsync,
        history: { more: () => false, loading: () => false, loadMore: noopAsync },
        list: noopAsync,
        fetch: noopAsync,
        more: () => false,
        archive: noopAsync,
        clearLoadFailed: noop,
      },
      set: noop,
      absolute: {},
      meta: {},
      directory: params.dir ?? "",
      project: undefined,
    } as unknown as SessionPageDeps["sync"],
    codeComponent: { current: () => undefined, set: noop } as unknown as SessionPageDeps["codeComponent"],
    command: { execute: noopAsync, register: noop, registry: { list: () => [] } } as unknown as SessionPageDeps["command"],
    comments: { add: () => ({ id: "" }), list: () => [] } as unknown as SessionPageDeps["comments"],
    globalSync: createPlaceholderGlobalSyncApi(),
    hostedUser: { user: () => undefined } as unknown as SessionPageDeps["hostedUser"],
    getSessionBase: options?.getSessionBase ?? (() => ""),
    agentLayout: {
      NewSessionView: options?.newSessionView ?? undefined,
      Header: { setup: () => () => null },
    } as unknown as SessionPageDeps["agentLayout"],
    preparePromptSubmit: options?.preparePromptSubmit,
    skipPromptAbort: options?.skipPromptAbort,
    onSessionAbort: options?.onSessionAbort,
    transformBeforeSubmit: options?.transformBeforeSubmit,
    serializePromptForSubmit: options?.serializePromptForSubmit,
    resolvePromptSubmitAgent: options?.resolvePromptSubmitAgent,
    ...s,
  }
}
