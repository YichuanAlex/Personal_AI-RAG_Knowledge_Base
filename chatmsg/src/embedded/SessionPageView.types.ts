import type { Component } from "vue"
import type {
  ShortcutItem,
  TitleBarMenuItem,
  AgentOption,
  ProviderOption,
} from "../sespage/SessionMainColumn.types"
import type { InlineTriggerSpec } from "../prompt/inline-trigger.types"
import type { ReasoningDisplay } from "../session/types"
import type { RestAuthBootstrapSource, RestAuthRequiredInfo } from "../session/restAuth.types"
import type { PromptLifecycleInfo } from "../session/useSessionSSE"
import type { WriteFileEventInfo } from "../msgpart/tools/toolEvents"

export type { PromptLifecycleInfo }

/** MDT 等工作台嵌入：首条消息前占位会话 id，与 chatmsg 内 `persistedSessionId` 对齐 */
export const MDT_EMBED_PENDING_SESSION_ID = "__mdt_pending__" as const

/**
 * `SessionPageView.vue` 的外部属性：最小入参（directory / apiBase 等），内部自行构建 deps/state/handlers；
 * SessionMainColumn 的 UI 配置 props 原样透传。
 */
export interface SessionPageViewProps {
  // ===== 必填（嵌入连接参数） =====
  /** 工作区目录（AgentRT 后端所需 directory 参数） */
  directory: string
  /** HTTP API 前缀，如 "/agentrt"（默认 "/agentrt"） */
  apiBase?: string

  // ===== 可选（会话初始化） =====
  /** 初始会话 ID（不传时进入新会话/欢迎状态） */
  sessionId?: string
  /** 默认 agent 名称，不传则从后端 /agent 接口获取 */
  defaultAgent?: string
  /** 当前用户 ID，用于数字分身（写入 X-Agentrt-User-Id header） */
  userId?: string
  /** doppel 仓 userCode（写入 X-Agentrt-User-Code，numeric userId 映射到 material/doppel/{userCode}/） */
  userCode?: string
  /** 默认模型配置 */
  defaultModel?: { providerID: string; modelID: string }

  /**
   * demo / iframe 备选：显式 POST /rest_auth。
   * Winex cookie 模式（VITE_REST_AUTH_MODE=cookie）下无需传入，发消息时由后端 Filter 同步。
   * 可为函数以便宿主动态刷新 token。
   */
  restAuthBootstrap?: RestAuthBootstrapSource
  /**
   * 当前 session 缺少有效 REST 登录且无法自动注入时回调（如无 bootstrap、注入失败）。
   * 宿主可在此刷新 token 并更新 restAuthBootstrap。
   */
  onRestAuthRequired?: (info: RestAuthRequiredInfo) => void | Promise<void>

  // ===== 可选（行为钩子） =====
  /** 自定义导航（默认 window.location.href） */
  navigate?: (path: string) => void
  /** 自定义 API 基路径获取（默认 () => ""） */
  getSessionBase?: () => string
  /** 自定义 i18n 字典（追加到 ZhDictionary） */
  i18nDict?: Record<string, string>
  /** 占位会话场景：提交前先创建 session */
  preparePromptSubmit?: (text: string) => Promise<boolean | void>
  /**
   * 与 `preparePromptSubmit` / 内置首轮创建配合：会话 id 首次落库后回调（如写入业务侧映射表）。
   * 内置 `embedFirstTurnCreateSession` 创建成功后会调用。
   */
  onSessionCreated?: (sessionId: string) => void | Promise<void>
  /**
   * SPA 嵌入（如 MDT）：首条用户消息前由组件内 `postCreateSession` 创建会话并更新 `params.id`，
   * 无需宿主再传 `preparePromptSubmit`。
   */
  embedFirstTurnCreateSession?: boolean
  /** 占位会话 id，默认 {@link MDT_EMBED_PENDING_SESSION_ID} */
  pendingSessionId?: string
  /** system 提示文本（注入到每次 prompt_async 请求的 system 字段），用于注入患者上下文等 */
  systemPrompt?: string
  /** 返回 true 时 abortSession 直接返回 */
  skipPromptAbort?: () => boolean
  /** 用户点击停止生成且 abort API 成功后回调 */
  onSessionAbort?: (info: { sessionId: string }) => void
  /**
   * 嵌入工作台等：从外部（如首页 dock）切入占位会话时，将首条用户文案交给本组件代为 `submitPrompt` 一次。
   * 须配合 `embedFirstTurnCreateSession` 与占位 `sessionId`；提交开始后会触发 `bootstrapPromptConsumed` 供宿主清空。
   */
  bootstrapPromptText?: string
  /**
   * 与 {@link bootstrapPromptText} 配套：首条消息待上传的本地文件（仅首轮 bootstrap 消费一次）。
   * 提交前会写入内部 `pendingPromptFiles`，与输入区内添加附件语义一致。
   */
  bootstrapPromptFiles?: File[]
  /** 无会话时的欢迎视图组件 */
  newSessionView?: Component
  /**
   * 欢迎页预填技能 chip（如从「新建智能体」跳入时注入 agent_create）。
   * 成功注入或用户提交后由组件 emit bootstrapSkillsConsumed。
   */
  bootstrapSkillNames?: string[]
  /** 欢迎页默认智能体（如 build）；与 bootstrapSkillNames 配套 */
  bootstrapAgentName?: string
  /**
   * 欢迎页（与 `newSessionView` 配套，如 demo WelcomeView）首条消息提交。
   * 不传时内置：创建会话、乐观写入 store、发起 prompt、跳转 `/session/{id}`。
   */
  welcomeSubmit?: (text: string) => void | Promise<void>
  /** 错误回调 */
  onError?: (error: string) => void
  /**
   * 嵌入场景：挂载后向宿主暴露程序化 `submitPrompt`（卸载时若返回函数则调用）。
   * 不含业务语义，仅用于宿主在外部触发与本页手动发送相同的路径。
   */
  onPromptSubmitReady?: (
    api: {
      submitText: (text: string) => void | Promise<void>
      getSessionId: () => string | undefined
    },
  ) => void | (() => void)

  // ===== 透传 SessionMainColumn UI 配置 =====
  /** 是否显示列顶会话标题栏；为 false 时不显示任何会话标题条（含内容区内联标题），默认 true */
  showTitleBar?: boolean
  /** 是否显示主对话区，默认 true */
  showContentArea?: boolean
  /** 是否显示底部输入区，默认 true */
  showPromptBar?: boolean
  /** 主对话区外层槽位背景 */
  contentBg?: string
  /** 对话正文字号，默认 `"13px"`（透传 SessionMainColumn.bodyFontSize，覆盖 `--font-size-base`） */
  bodyFontSize?: string
  /** 覆盖 bot 名称 */
  botName?: string
  /** 覆盖 bot 头像 URL */
  botAvatar?: string
  /** 覆盖 user 名称 */
  userName?: string
  /** 覆盖 user 头像 URL */
  userAvatar?: string
  /** 输入框占位文本 */
  placeholder?: string
  /** 输入区快捷按钮列表 */
  shortcuts?: ShortcutItem[]
  /** 发送按钮左侧的扩展内容（附件按钮、语音按钮等） */
  promptExtra?: Component
  /** 可选智能体列表 */
  agents?: AgentOption[]
  /** 可选模型列表 */
  providers?: ProviderOption[]
  /** 是否显示底部「技能」选择器，默认 false */
  showSkillPicker?: boolean
  /** 是否显示底部「连接器」选择器，默认 false */
  showConnectorPicker?: boolean
  /** 是否显示底部「数据源」选择器，默认 false */
  showDatasourcePicker?: boolean
  /** 标题栏菜单扩展项 */
  titleBarMenuItems?: TitleBarMenuItem[]
  /** 是否显示每轮对话底部的操作按钮，默认 false */
  showTurnActions?: boolean
  /** 是否显示文件变更 accordion，默认 false（嵌入场景通常不需要） */
  showDiffs?: boolean
  /** 推理过程展示布局：viewport（默认）| inline */
  reasoningDisplay?: ReasoningDisplay
  /** 内联触发器列表：宿主声明哪些前缀（如 /、@:）要拦截 */
  inlineTriggers?: InlineTriggerSpec[]
  /** 内联弹窗挂载组件（宿主传入，chatmsg 在输入框旁渲染） */
  inlinePopupSlot?: Component
  /** 发送前改写文本（宿主可选注入，将输入框显示文本转为后端约定格式） */
  transformBeforeSubmit?: (rawText: string) => string | Promise<string>
  /** 将输入框 DOM 序列化为提交用纯文本（如 chip → `@patient:id`） */
  serializePromptForSubmit?: (inputEl: HTMLDivElement) => string
  /**
   * 一轮 prompt 结束（SSE idle / prompt.complete / prompt_error 合并去重后）。
   * 在内部 PromptSubmitHandler 重置 sending 之后触发，供宿主（如 MDT 工作台）刷新右侧面板等。
   */
  onPromptStop?: (info: PromptLifecycleInfo) => void
  /**
   * Agent 已接管当前 prompt：SSE `prompt.start`（后端进入推理）或 `session.status → busy` 兜底。
   * 早于首条 text 流式输出；不是用户点击发送瞬间。
   */
  onPromptStart?: (info: PromptLifecycleInfo) => void

  // ===== 写文件交互回调（深层工具组件经 provide/inject 冒泡到宿主） =====
  /**
   * write_begin 进入「已创建」状态（文件已落盘）时触发。
   * 宿主可据此刷新右侧工作空间面板，把新文件展示出来。
   * 仅在 running → created 切换时触发一次，历史消息回放不触发。
   */
  onFileCreated?: (info: WriteFileEventInfo) => void
  /**
   * 用户点击 write_begin 文件名 chip 时触发。
   * 宿主可据此在右侧弹出文件查看面板，展示该文件内容。
   */
  onFileOpen?: (info: WriteFileEventInfo) => void
}