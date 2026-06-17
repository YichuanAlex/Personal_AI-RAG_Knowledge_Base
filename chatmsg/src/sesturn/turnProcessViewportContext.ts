import type { ComputedRef, InjectionKey } from "vue"

/** 过程区内用户展开子项时放宽视口高度（不暂停贴底） */
export type TurnProcessPinScroll = () => void

export const turnProcessPinScrollKey: InjectionKey<TurnProcessPinScroll> = Symbol(
  "turnProcessPinScroll",
)

/** 过程视口面板是否处于展开态（折叠时由标题行展示摘要） */
export const turnProcessPanelExpandedKey: InjectionKey<ComputedRef<boolean>> = Symbol(
  "turnProcessPanelExpanded",
)
