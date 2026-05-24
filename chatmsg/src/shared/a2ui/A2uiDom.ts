/**
 * A2UI DOM 辅助操作
 *
 * 创建 loading spinner、错误显示等 DOM 元素。
 * A2UI 的 CSS 由 win-design-a2ui-vue 组件自带，在 A2uiRender 动态导入时自动加载。
 */
export class A2uiDom {
  private static readonly SPINNER_MIN_DURATION = 300
  private static spinnerTimers = new Map<HTMLElement, ReturnType<typeof setTimeout>>()

  /**
   * 创建 loading spinner 元素
   */
  static createLoadingSpinner(): HTMLElement {
    const spinner = document.createElement("div")
    spinner.className = "markdown-a2ui-loading"
    spinner.setAttribute("data-a2ui-loading", "true")
    spinner.innerHTML = `<div class="markdown-a2ui-spinner"></div><span class="markdown-a2ui-spinner-text">Loading A2UI...</span>`
    return spinner
  }

  /**
   * 确保容器上有 loading spinner
   */
  static ensureLoadingSpinner(container: HTMLElement): void {
    if (container.querySelector("[data-a2ui-loading]")) return
    const spinner = A2uiDom.createLoadingSpinner()
    container.appendChild(spinner)
  }

  /**
   * 释放 loading spinner（最少显示 SPINNER_MIN_DURATION）
   */
  static async releaseLoadingSpinner(container: HTMLElement): Promise<void> {
    const spinner = container.querySelector("[data-a2ui-loading]")
    if (!spinner || !(spinner instanceof HTMLElement)) return
    const existingTimer = A2uiDom.spinnerTimers.get(container)
    if (existingTimer) {
      clearTimeout(existingTimer)
      A2uiDom.spinnerTimers.delete(container)
    }
    await new Promise<void>((resolve) => {
      const timer = setTimeout(() => {
        spinner.remove()
        A2uiDom.spinnerTimers.delete(container)
        resolve()
      }, A2uiDom.SPINNER_MIN_DURATION)
      A2uiDom.spinnerTimers.set(container, timer)
    })
  }

  /**
   * 创建错误显示元素
   */
  static createError(message: string): HTMLElement {
    const error = document.createElement("div")
    error.className = "markdown-a2ui-error"
    error.innerHTML = `<div class="markdown-a2ui-error-icon">⚠</div><div class="markdown-a2ui-error-text">${message}</div>`
    return error
  }

  /**
   * 等待 spinner 最少显示时间
   */
  static async waitSpinnerMinDuration(container: HTMLElement): Promise<void> {
    await A2uiDom.releaseLoadingSpinner(container)
  }
}