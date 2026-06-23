import { shallowRef, type Ref } from "vue"
import type { DialogApi } from "../widget/dialog/Dialog"

/** 嵌入 SessionPageView 用的轻量对话框 API（分享、保存查询等） */
export function createEmbeddedDialogApi(): {
  api: DialogApi
  render: Ref<(() => unknown) | null>
} {
  const render = shallowRef<(() => unknown) | null>(null)
  const api: DialogApi = {
    active: false,
    show(fn) {
      render.value = fn
      api.active = true
    },
    close() {
      render.value = null
      api.active = false
    },
  }
  return { api, render }
}
