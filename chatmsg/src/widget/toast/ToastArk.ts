export type ToastOptions = { title: string; description?: string; variant?: string }

/** 轻量 Toast 占位，宿主可替换为真实 UI */
export const ToastArk = {
  showToast: (o: ToastOptions): void => {
    if (typeof console !== "undefined") {
      // eslint-disable-next-line no-console
      console.warn("[agentrt-chatmsg ToastArk]", o.title, o.description ?? "", o.variant ?? "")
    }
  },
}