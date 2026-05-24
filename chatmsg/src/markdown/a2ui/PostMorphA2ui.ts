import type { A2uiPipe } from "./A2uiPipe"

/**
 * morphdom 之后与 A2ui 实例相关的 DOM 同步
 *
 * 补 loading、转换误识别代码块、触发渲染管线。
 */
export class PostMorphA2ui {
  /**
   * 为未完成数据的 a2ui 容器挂上 loading
   *
   * 代码块转换已在 morphdom 之前完成（PreMorphA2ui），此处仅需一轮 spinner 检查。
   */
  static ensureA2uiSpinners(container: HTMLElement, a2ui: A2uiPipe): void {
    const a2uiContainers = container.querySelectorAll(".markdown-a2ui-container")
    for (const el of a2uiContainers) {
      if (el instanceof HTMLElement) {
        const dataAttr = el.getAttribute("data-a2ui-data")
        const isEmpty = el.getAttribute("data-a2ui-empty") === "true"
        const isIncomplete = el.getAttribute("data-a2ui-incomplete") === "true"
        const isRendered = el.getAttribute("data-a2ui-rendered") === "true"

        if (isRendered) continue

        // 数据完整时清除 incomplete/empty 标记
        if ((isEmpty || isIncomplete) && dataAttr && a2ui.isA2uiDataComplete(dataAttr)) {
          el.removeAttribute("data-a2ui-incomplete")
          el.removeAttribute("data-a2ui-empty")
        }

        const isEmptyNow = el.getAttribute("data-a2ui-empty") === "true"
        const isIncompleteNow = el.getAttribute("data-a2ui-incomplete") === "true"
        if (isEmptyNow || isIncompleteNow || !dataAttr || !a2ui.isA2uiDataComplete(dataAttr)) {
          a2ui.ensureLoadingSpinner(el)
        }
      }
    }
  }

  /**
   * 异步：必要时重新 setup，并 processContainers
   */
  static runA2uiPipeline(input: {
    container: HTMLDivElement
    a2ui: A2uiPipe
    sink: { lastRoot: HTMLDivElement | null; cleanup?: () => void }
    setupA2ui: (a2ui: A2uiPipe, root: HTMLDivElement) => Promise<() => void>
  }): void {
    const { container, a2ui, sink, setupA2ui } = input
    void (async () => {
      if (container !== sink.lastRoot) {
        sink.cleanup?.()
        sink.cleanup = await setupA2ui(a2ui, container)
        sink.lastRoot = container
      }
      await a2ui.processContainers(container)
    })()
  }
}