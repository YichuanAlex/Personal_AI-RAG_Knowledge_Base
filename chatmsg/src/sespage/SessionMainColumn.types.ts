import type { Component } from "vue"
import type { SessionPageDeps, SessionPageState, SessionPageHandlers } from "./SessionPage.types"
import type { ReasoningDisplay } from "../session/types"
import type { InlineTriggerSpec } from "../prompt/inline-trigger.types"

/** 快捷按钮项 */
export interface ShortcutItem {
  label: string
  /** 供宿主埋点或路由；不传 `prompt` 时点击不会自动发消息 */
  action?: string
  /** 非空时点击将直接提交该文案（与输入框发送同源 `submitPrompt` / `welcomeSubmit`） */
  prompt?: string
}

/** 标题栏菜单扩展项 */
export interface TitleBarMenuItem {
  label: string
  handler: () => void
}

/** 智能体选项（从后端 /agent 接口获取） */
export interface AgentOption {
  name: string
  display_name?: string
  description?: string
  mode?: string
  hidden?: boolean
  __avatar?: {
    userId: string
    instanceId: string
    avatarDir?: string
    avatarUrl?: string
    instanceName?: string
  }
}

/** 模型提供商选项（从后端 /provider 接口获取） */
export interface ProviderOption {
  id: string
  name?: string
  models?: Record<string, { id?: string; name?: string }>
}

/** SessionMainColumn 配置属性 — 所有分区和功能通过此接口配置 */
export interface SessionMainColumnProps {
  // ===== 数据层 (必填) =====
  deps: SessionPageDeps
  state: SessionPageState
  handlers: SessionPageHandlers

  // ===== 分区开关 =====
  /** 是否显示列顶会话标题栏；为 false 时不显示任何会话标题条（内容区内联标题已固定关闭），默认 true */
  showTitleBar?: boolean
  /** 是否显示主对话区，默认 true */
  showContentArea?: boolean
  /** 是否显示底部输入区，默认 true */
  showPromptBar?: boolean
  /**
   * 无持久化会话时仍显示底部输入区（欢迎页 / 首次提问）。
   * 须配合 `showContentArea: false` 使用，避免在 `NewSessionView` 内再嵌出自身导致递归。
   */
  welcomePromptMode?: boolean
  /** 欢迎页模式下提交输入文本（与 welcomePromptMode 配合使用） */
  welcomeSubmit?: (text: string) => void | Promise<void>
  /** 欢迎页等场景下覆盖「发送中」状态（禁用发送、不走会话内 abort） */
  promptBusyOverride?: boolean

  // ===== 对话区样式 =====
  /**
   * 主对话区**外层**槽位背景，默认 `var(--background-base)`。
   * 默认情况下内层滚动「纸张」仍为白底+浅阴影；仅当传入**其它**取值时才与内层 `data-session-content-area` 同步。
   */
  contentBg?: string

  /**
   * 对话正文（markdown 段落、最终回复）字号，通过覆盖 `--font-size-base` 实现。
   * 默认 `"13px"`；传入任意合法 CSS 字号值以整体缩放正文。
   */
  bodyFontSize?: string

  // ===== 身份覆盖 =====
  /** 覆盖 bot 名称 */
  botName?: string
  /** 覆盖 bot 头像 URL */
  botAvatar?: string
  /** 覆盖 user 名称 */
  userName?: string
  /** 覆盖 user 头像 URL */
  userAvatar?: string

  // ===== 输入区配置 =====
  /** 输入框占位文本 */
  placeholder?: string
  /** 输入区快捷按钮列表 */
  shortcuts?: ShortcutItem[]
  /** 发送按钮左侧的扩展内容（附件按钮、语音按钮等） */
  promptExtra?: Component

  // ===== 智能体 / 模型选择 =====
  /**
   * 可选智能体列表。不传时由 SessionMainColumn 根据 `deps.params.dir`（或 `deps.sync.directory`）请求 AgentRT `/agent`。
   * 传入空数组表示强制不使用后端列表。
   */
  agents?: AgentOption[]
  /**
   * 可选模型列表。不传时同上请求 `/provider`。
   * 传入空数组表示强制不使用后端列表。
   */
  providers?: ProviderOption[]

  // ===== 标题栏配置 =====
  /** 标题栏菜单扩展项（追加到默认菜单之后） */
  titleBarMenuItems?: TitleBarMenuItem[]

  // ===== 操作栏配置 =====
  /** 是否显示每轮对话底部的操作按钮（复制/导出/分享/反馈），默认 false */
  showTurnActions?: boolean
  /** 是否显示文件变更 accordion，默认 false */
  showDiffs?: boolean
  /** 推理过程展示布局，默认 viewport */
  reasoningDisplay?: ReasoningDisplay

  // ===== 内联快捷指令 =====
  /** 内联触发器列表：宿主声明哪些前缀（如 /、@:）要拦截 */
  inlineTriggers?: InlineTriggerSpec[]
  /** 内联弹窗挂载组件（宿主传入，chatmsg 在输入框旁渲染） */
  inlinePopupSlot?: Component

  /** 是否显示底部「技能」选择器，默认 false */
  showSkillPicker?: boolean
  /** 是否显示底部「连接器」选择器，默认 false */
  showConnectorPicker?: boolean
  /** 是否显示底部「数据源」选择器，默认 false */
  showDatasourcePicker?: boolean

  /**
   * 为 true 时：供 `SessionPageView` 嵌入宿主。
   * - 不因 URL 含 `/mainapp` 走主壳贴边分支；
   * - 主列横向撑满（不做 max-width 居中收窄）；
   * - `.session-thread-paper` 无圆角边框、无纸张阴影。
   */
  embeddedReadableLayout?: boolean
}