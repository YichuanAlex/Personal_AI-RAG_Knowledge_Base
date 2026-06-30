// Vue 组件
export { default as SessionPageView } from "./embedded/SessionPageView.vue"
export type { SessionPageViewProps, PromptLifecycleInfo } from "./embedded/SessionPageView.types"
export { MDT_EMBED_PENDING_SESSION_ID } from "./embedded/SessionPageView.types"
export type {
  RestAuthBootstrap,
  RestAuthBootstrapSource,
  RestAuthRequiredInfo,
  RestAuthRequiredReason,
} from "./session/restAuth.types"
export {
  injectRestAuthForSession,
  injectRestAuthToAllSessions,
  injectRestAuthToSession,
  ensureSessionRestAuth,
  applyRestAuthBootstrapIfNeeded,
  setGlobalRestAuth,
  setGlobalRestAuthBootstrap,
  getGlobalRestAuth,
  getGlobalRestAuthBootstrap,
  getGlobalRestAuthUserCode,
  clearGlobalRestAuth,
  persistDemoRestAuth,
  restoreDemoRestAuth,
  resolveRestAuthBootstrap,
} from "./session/restAuthInject"
export {
  postRestAuthInject,
  postRestAuthContext,
  postWorkspaceRestAuthContext,
  fetchSessionRestAuth,
  fetchWorkspaceRestAuth,
  syncWorkspaceRestToSession,
  getSessionRequestHeaders,
  type RestAuthResult,
} from "./session/SessionApi"
export {
  fetchDbStatus,
  fetchDatasourceList,
  patchSessionDatasource,
  patchWorkspaceDatasource,
  postWorkspaceDbConnect,
  syncWorkspaceDbToSession,
  datasourceStatusClass,
  resolveDatasourceLabel,
  type DbStatusPayload,
  type DbDatasourceItem,
  type DatasourceItem,
  type DatasourceListPayload,
  type DatasourceAuth,
  type DbConnectResult,
} from "./session/DbSessionApi"
export {
  fetchAgentConnectors,
  patchSessionConnector,
  patchWorkspaceConnector,
  type ConnectorItem,
  type ConnectorKind,
  type ConnectorListPayload,
  type ConnectorStatus,
  type RestConnectorAuth,
} from "./session/ConnectorSessionApi"
export {
  setAgentrtHttpPrefix,
  getAgentrtHttpPrefix,
  readRestAuthDefaultsFromEnv,
  readRestAuthModeFromEnv,
  isCookieRestAuthMode,
  readRestAuthBearerFromEnv,
  type RestAuthDefaults,
  type RestAuthMode,
} from "./session/AgentrtHttp"
export { PromptArea } from "./prompt/PromptArea"
export type { PromptAreaProps } from "./prompt/PromptArea"

// 内联快捷指令类型
export type {
  InlineTriggerSpec,
  InlineTriggerContext,
  InlinePaletteContext,
  PromptInputApi,
  InlinePopupSlotProps,
  InlineTriggerResult,
  InlineTriggerSubmitResult,
  InlineTriggerSubmitShortcutEcho,
} from "./prompt/inline-trigger.types"
export { default as InlineCommandPalette } from "./prompt/InlineCommandPalette.vue"
export {
  WORKSPACE_NODE_DRAG_MIME,
  buildWorkspaceDragPayload,
  parseWorkspaceDragPayload,
  type WorkspaceDragNodePayload,
} from "./prompt/workspace-drag"
export {
  insertWorkspaceFileChip,
  insertWorkspaceFileChipAtCaret,
  materializeWorkspaceFileChipsInClone,
  type WorkspaceFileMention,
} from "./prompt/workspace-file-chip"
export {
  caretRectToAnchor,
  caretRectToAnchorTopRight,
  getComposerCaretRect,
  getMentionTriggerRect,
  layoutMentionPopupAboveCaret,
  layoutMentionPopupAtCaretTopRight,
  type CaretAnchorPoint,
} from "./prompt/composerCaretGeometry"

// 工具函数
export { resolveQueryFileContent } from "./prompt/resolveQueryFileContent"
export { applySelectedSkillsToPrompt } from "./prompt/promptSkillUtils"
export { parseComposerForSubmit, insertSkillChip } from "./prompt/skill-chip"
export { fetchAgentSkills, type AgentSkillItem } from "./session/SkillSessionApi"
export {
  provideAgentrtSessionDirectory,
  getAgentrtSessionDirectory,
} from "./session/AgentrtSessionDirectory"
export { readAgentrtDefaultWorkspaceDirectory } from "./session/AgentrtHttp"

// 会话页核心零件（嵌入场景组装用）
export { PageHandlers } from "./sespage/PageHandlers"
export { PageSingletons } from "./sespage/PageSingletons"
export type { SessionPageSingletons } from "./sespage/PageSingletons"
export { PageState } from "./sespage/PageState"

// 核心类型
export type { SessionPageDeps } from "./sespage/SessionPage.types"
export type { ReasoningDisplay } from "./session/types"

// 上下文提供者
export { PromptContext } from "./prompt/PromptContext"
export { SessionDataContext } from "./session/SessionDataContext"
export type { SessionDataContextProviderProps } from "./session/SessionDataContext"
export { GlobalSyncContext, createPlaceholderGlobalSyncApi } from "./runtime/sync/GlobalSyncContext"
export { MarkedContext } from "./markdown/context/MarkedContext"

// 国际化
export { ZhDictionary } from "./runtime/i18n/ZhDictionary"

// 样式
import "./runtime/theme/styles/ui-session.css"
