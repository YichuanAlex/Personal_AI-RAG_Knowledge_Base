import type { Component, InjectionKey } from "vue"

/** 文件 diff 视图组件（与宿主 `DiffComponent` 对齐，未注入时工具页回退为纯文本） */
export const DiffComponentKey: InjectionKey<Component | undefined> = Symbol("agentrt.chatmsg.DiffComponent")
/** 代码高亮/只读文件视图 */
export const CodeComponentKey: InjectionKey<Component | undefined> = Symbol("agentrt.chatmsg.CodeComponent")
/** 变更行数等摘要（可选） */
export const DiffChangesKey: InjectionKey<Component | undefined> = Symbol("agentrt.chatmsg.DiffChanges")
