import SessionMainColumnVue from "./SessionMainColumn.vue"

export type { SessionMainColumnProps, ShortcutItem, TitleBarMenuItem, AgentOption, ProviderOption } from "./SessionMainColumn.types"
export type { InlineTriggerSpec } from "../prompt/inline-trigger.types"

export class SessionMainColumn {
  static View = SessionMainColumnVue
}