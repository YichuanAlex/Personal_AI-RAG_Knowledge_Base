import { inject, provide, type InjectionKey } from "vue"

export interface SessionInfoForAgent {
  id: string
  projectID: string
  directory: string
  title: string
}

/** 宿主注入的提示区行为配置 */
export interface AgentPromptBehaviorOptions {
  suggestions?: string[]
  placeholderHint?: string
  onSessionCreated?: (session: SessionInfoForAgent) => void
  modelSelectorHideSearchBar?: boolean
}

const agentPromptBehaviorSymbol: InjectionKey<AgentPromptBehaviorOptions> = Symbol("AgentPromptBehavior")

/**
 * Agent 提示区行为上下文（Vue 版）
 */
export class AgentPromptBehavior {
  static provide(value: AgentPromptBehaviorOptions) {
    provide(agentPromptBehaviorSymbol, value)
  }

  static use(): AgentPromptBehaviorOptions | undefined {
    return inject(agentPromptBehaviorSymbol)
  }
}