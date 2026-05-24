import PromptAreaVue from "./PromptArea.vue"

export type { PermissionRequest, PromptAreaProps } from "./PromptArea.types"

/** 会话页底部输入区域：权限条与 PromptInput */
export class PromptArea {
  static View = PromptAreaVue
}
