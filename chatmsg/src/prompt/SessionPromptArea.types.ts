import type { Component } from "vue"
import type { SessionPageDeps, SessionPageState, SessionPageHandlers } from "../sespage/SessionPage.types"

/** [`SessionPromptArea`](./SessionPromptArea.vue) 的入参：底部 dock 壳 + 内嵌 `PromptArea` */
export interface SessionPromptAreaProps {
  deps: SessionPageDeps
  state: SessionPageState
  handlers: SessionPageHandlers
  centered: boolean
  persistedSessionId: string | undefined
  /** 叠在输入区上方的插槽内容（如工具条） */
  abovePrompt?: Component | null
}
