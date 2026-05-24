import { defineComponent, inject, provide, type InjectionKey } from "vue"
import type { AgentSessionLayoutConfig } from "./AgentSessionLayout.types"

export type { AgentSessionLayoutConfig, AgentSaveQueryDialogProps, AgentSessionTurnIdentity } from "./AgentSessionLayout.types"

const agentSessionLayoutKey: InjectionKey<AgentSessionLayoutConfig> = Symbol("AgentSessionLayout")

const Provider = defineComponent({
  name: "AgentSessionLayoutProvider",
  props: {
    value: { type: Object, required: true },
  },
  setup(props, { slots }) {
    provide(agentSessionLayoutKey, props.value as AgentSessionLayoutConfig)
    return () => slots.default?.()
  },
})

/**
 * 宿主会话布局配置上下文（Vue provide/inject）
 */
export class AgentSessionLayout {
  static Provider = Provider

  static use(): AgentSessionLayoutConfig | undefined {
    return inject(agentSessionLayoutKey, undefined)
  }
}
