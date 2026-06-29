import type { InjectionKey } from "vue"

/** 写文件相关事件载荷：始终带「完整路径」与「文件名」 */
export interface WriteFileEventInfo {
  /** write_begin 工具入参中的文件路径（可能是相对或绝对，取决于 LLM 输出） */
  path: string
  /** 由 path 取出的文件名部分 */
  fileName: string
}

/**
 * chatmsg 工具层往宿主冒泡的交互事件总线。
 * 通过 `provide(ChatmsgToolEventsKey, ...)` 从 SessionPageView 注入，
 * 深层工具组件（如 WriteBeginToolPart）`inject` 后向上通知宿主。
 */
export interface ChatmsgToolEvents {
  /**
   * write_begin 进入「已创建」状态（文件已落盘创建）时触发。
   * 宿主可据此刷新右侧工作空间面板，把新文件展示出来。
   * 仅在 running → created 的状态切换时触发一次，历史消息回放不触发。
   */
  onWriteFileCreated?: (info: WriteFileEventInfo) => void
  /**
   * 用户点击 write_begin 文件名 chip 时触发。
   * 宿主可据此在右侧弹出文件查看面板，展示该文件内容。
   */
  onWriteFileOpen?: (info: WriteFileEventInfo) => void
}

/** provide/inject 注入键；未提供时 inject 返回 undefined，工具组件应安全忽略。 */
export const ChatmsgToolEventsKey: InjectionKey<ChatmsgToolEvents> = Symbol("chatmsgToolEvents")
