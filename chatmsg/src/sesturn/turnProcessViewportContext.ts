import type { InjectionKey } from "vue"

/** 过程区内用户展开子项时暂停贴底滚动，避免中间步骤被挤出视口 */
export type TurnProcessPinScroll = () => void

export const turnProcessPinScrollKey: InjectionKey<TurnProcessPinScroll> = Symbol(
  "turnProcessPinScroll",
)
