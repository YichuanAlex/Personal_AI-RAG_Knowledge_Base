import type { AgentOption, ProviderOption } from "../sespage/SessionMainColumn.types"
import type { Component } from "vue"
import type { InlineTriggerSpec, InlineTriggerSubmitResult } from "./inline-trigger.types"
import type { AgentSkillItem } from "../session/SkillSessionApi"
import type { ReasoningDisplay } from "../session/types"

/** 输入区待发送附件展示项（药丸） */
export interface PendingPromptFileItem {
  id: string
  name: string
  /** 字节数，来自 `File.size` */
  size?: number
  /** 展示用扩展名缩写，如 MD、TXT、DOCX */
  extLabel?: string
}

/** 权限请求展示用：permission 名与 patterns */
export interface PermissionRequest {
  permission: string
  patterns: string[]
}

/** 底部输入区 props */
export interface PromptAreaProps {
  centered: boolean
  /** 主列嵌入卡片内：去掉外层水平 padding / max-width，避免与 session shell 重复留白 */
  embedded?: boolean
  /** 传给内部 PromptInput 根节点的 class */
  inputClass?: string
  flushHorizontal?: boolean
  request: PermissionRequest | undefined
  responding: boolean
  onDecide: (response: "once" | "always" | "reject") => void
  promptReady: boolean
  promptFallback: string
  inputRef: (el: HTMLDivElement) => void
  newSessionWorktree: string
  onNewSessionWorktreeReset: () => void
  onSubmit: () => void
  modelSelectorHideSearchBar?: boolean
  language: { t: (key: string) => string }
  resolveQueryFileContent?: (path: string, directory: string) => Promise<string | null>
  queryListProvider?: () => Promise<
    Array<{ id: string; name: string; scope: "library" | "personal"; userId?: string }>
  >
  /** 覆盖默认 `language.t('prompt.placeholder')` */
  placeholderOverride?: string
  /**
   * 与原先 SessionMainColumn 一致：按工作区目录从 AgentRT 拉取 agent/provider 列表。
   * 未传时 PromptArea 内部依次尝试：`getAgentrtSessionDirectory()`（见 `provideAgentrtSessionDirectory`）、
   * 环境变量 `VITE_AGENTRT_DIRECTORY`（`readAgentrtDefaultWorkspaceDirectory`）。
   * 与 `pickerAgentsOverride` / `pickerProvidersOverride` 组合行为同 `useSessionAgentProviderCatalog`。
   */
  pickerWorkspaceDirectory?: () => string
  /** 对应 SessionMainColumn 的 `agents` prop：`undefined` 表示完全走后端列表 */
  pickerAgentsOverride?: () => AgentOption[] | undefined
  /** 对应 SessionMainColumn 的 `providers` prop */
  pickerProvidersOverride?: () => ProviderOption[] | undefined
  /** 未传时组件内用本地状态 + `readAgentrtDefaultsFromEnv` 默认展示 */
  pickerSelectedAgentName?: string
  pickerSelectedProviderId?: string
  pickerSelectedModelId?: string
  /** 未传时选择结果仅写入组件内本地状态 */
  onPickerSelectAgent?: (name: string) => void
  onPickerSelectModel?: (providerId: string, modelId: string) => void
  pickerAgentsEmptyText?: string
  pickerModelsEmptyText?: string
  /** 当前会话 ID — 供数据源下拉与 PATCH /session/:id/datasource */
  pickerSessionId?: () => string | undefined
  /** 用户切换数据源后插入会话系统提示（由宿主写入 optimistic assistant 消息） */
  onDatasourceSwitchNotice?: (notice: string) => void
  pickerDatasourceEmptyText?: string
  pickerDatasourceListEmptyText?: string
  /** 是否正在发送中（发送按钮变为停止态） */
  sending?: boolean
  /** 点击停止时回调 */
  onAbort?: () => void
  /** 待发送附件（药丸展示） */
  pendingPromptFiles?: PendingPromptFileItem[]
  /** 选中本地文件后回调（回形针） */
  onAddPromptFiles?: (files: FileList | File[]) => void
  /** 移除一条待发送附件 */
  onRemovePromptFile?: (id: string) => void
  /** `<input type="file" accept>`，默认与上传白名单一致 */
  fileUploadAccept?: string
  /** 内联触发器列表：宿主声明哪些前缀要拦截 */
  inlineTriggers?: InlineTriggerSpec[]
  /** 内联弹窗挂载组件 */
  inlinePopupSlot?: Component
  /** 内联指令返回 `{ submitPrompt }` 时提交（与底部快捷按钮同源） */
  onInlineSubmitPrompt?: (payload: InlineTriggerSubmitResult) => void
  /** 待办 Dock 是否可见（与底部待办按钮联动） */
  todoDockVisible?: boolean
  /** 切换待办 Dock 显隐；未传则不展示待办按钮 */
  onToggleTodoDock?: () => void
  /** 是否显示底部「技能」选择器，默认 false */
  showSkillPicker?: boolean
  /** 是否显示底部「连接器」选择器，默认 false */
  showConnectorPicker?: boolean
  /** 是否显示底部「数据源」选择器，默认 false */
  showDatasourcePicker?: boolean
  /** 推理过程展示布局（与消息区联动） */
  reasoningDisplay?: ReasoningDisplay
  /** 切换 viewport / inline；未传则不展示切换器 */
  onReasoningDisplayChange?: (mode: ReasoningDisplay) => void
}
