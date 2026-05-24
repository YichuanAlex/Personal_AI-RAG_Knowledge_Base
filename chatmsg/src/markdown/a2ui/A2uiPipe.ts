import { A2uiDom } from "../../shared/a2ui/A2uiDom"
import { A2uiMarked } from "./A2uiMarked"
import { A2uiRender } from "../../shared/a2ui/A2uiRender"
import type { MarkedExtension } from "../../shared/types/a2ui"

/**
 * A2UI 渲染门面类（参照 Chart.ts 的架构）
 *
 * 每个 markdown 根容器绑定一个 A2ui 实例，
 * 负责统一暴露 A2UI markdown 扩展与渲染管线相关能力。
 */
export class A2uiPipe {
  private containerObserver: MutationObserver | null = null

  public escapeHtml(text: string): string {
    return A2uiMarked.escapeHtml(text)
  }

  public getMarkedExtension(): MarkedExtension {
    return A2uiMarked.getMarkedExtension((text: string) => this.escapeHtml(text))
  }

  public isA2uiDataComplete(data: string): boolean {
    return A2uiRender.isA2uiDataComplete(data)
  }

  public createLoadingSpinner(): HTMLElement {
    return A2uiDom.createLoadingSpinner()
  }

  public ensureLoadingSpinner(container: HTMLElement): void {
    A2uiDom.ensureLoadingSpinner(container)
  }

  public releaseLoadingSpinner(container: HTMLElement): Promise<void> {
    return A2uiDom.releaseLoadingSpinner(container)
  }

  public createError(message: string): HTMLElement {
    return A2uiDom.createError(message)
  }

  /**
   * 处理容器中所有未渲染的 a2ui 容器（仅渲染数据完整且未标记 incomplete 的）
   */
  public async processContainers(root: HTMLDivElement): Promise<void> {
    await A2uiRender.processAllContainers(root)
  }

  /**
   * 初始化 A2UI 渲染管线：处理容器 + 启动 MutationObserver
   *
   * Observer 仅在数据变为完整时触发渲染，避免循环。
   */
  public async setup(root: HTMLDivElement): Promise<() => void> {
    await this.processContainers(root)
    this.containerObserver = new MutationObserver((mutations, observer) => {
      const pendingContainers: HTMLElement[] = []
      const pendingFormContainers: HTMLElement[] = []
      const isStandard = (el: HTMLElement) => el.classList.contains("markdown-a2ui-container")
      const isForm = (el: HTMLElement) => el.classList.contains("markdown-a2ui-form-container")
      // 收集本次变更涉及的所有 a2ui 容器
      for (const mutation of observer.takeRecords()) {
        for (const node of mutation.addedNodes) {
          if (node instanceof HTMLElement) {
            if (isStandard(node)) pendingContainers.push(node)
            if (isForm(node)) pendingFormContainers.push(node)
            // 子树中新增的容器
            node.querySelectorAll?.(".markdown-a2ui-container").forEach((c) => {
              if (c instanceof HTMLElement) pendingContainers.push(c)
            })
            node.querySelectorAll?.(".markdown-a2ui-form-container").forEach((c) => {
              if (c instanceof HTMLElement) pendingFormContainers.push(c)
            })
          }
        }
        if (mutation.type === "attributes" && mutation.target instanceof HTMLElement) {
          if (isStandard(mutation.target)) pendingContainers.push(mutation.target)
          if (isForm(mutation.target)) pendingFormContainers.push(mutation.target)
        }
      }

      // a2ui-form 容器：异步展开为标准容器再渲染
      const uniqueForms = Array.from(new Set(pendingFormContainers))
      for (const formEl of uniqueForms) {
        if (!formEl.isConnected) continue
        if (formEl.getAttribute("data-a2ui-rendered") === "true") continue
        if (
          formEl.getAttribute("data-a2ui-incomplete") === "true" &&
          !A2uiRender.isLenientFormPayloadExpandable(formEl)
        ) {
          this.ensureLoadingSpinner(formEl)
          continue
        }
        // 异步触发；展开过程中会自行写 data-a2ui-data 并切 class
        // 失败 / 模板拉取错误已经在 expandFormContainer 内呈现错误，无需在此 catch
        void import("../../shared/a2ui/A2uiRender").then((m) =>
          m.A2uiRender.expandFormContainer(formEl).catch((e) =>
            console.error("[A2UI] form expand failed:", e),
          ),
        )
      }

      // 对每个容器判定：是否可立即渲染
      const unique = Array.from(new Set(pendingContainers))
      for (const container of unique) {
        if (!container.isConnected) continue
        const isRendered = container.getAttribute("data-a2ui-rendered") === "true"
        const isIncomplete = container.getAttribute("data-a2ui-incomplete") === "true"
        const isEmpty = container.getAttribute("data-a2ui-empty") === "true"
        const dataAttr = container.getAttribute("data-a2ui-data")

        // 已渲染 → 跳过（避免循环）
        if (isRendered) continue

        // 数据完整时清除 incomplete 标记（流式场景下数据可能已到达但 incomplete 未被 morphdom 清除）
        if ((isIncomplete || isEmpty) && dataAttr && this.isA2uiDataComplete(dataAttr)) {
          container.removeAttribute("data-a2ui-incomplete")
          container.removeAttribute("data-a2ui-empty")
        }

        // 仍然 incomplete / empty → 确保 loading
        const isIncompleteNow = container.getAttribute("data-a2ui-incomplete") === "true"
        const isEmptyNow = container.getAttribute("data-a2ui-empty") === "true"
        if (isIncompleteNow || isEmptyNow || !dataAttr) {
          this.ensureLoadingSpinner(container)
          continue
        }
        // 数据完整 → 渲染
        if (this.isA2uiDataComplete(dataAttr)) {
          A2uiRender.renderContainer(container).catch((e) =>
            console.error("[A2UI] Observer render failed:", e),
          )
        } else {
          this.ensureLoadingSpinner(container)
        }
      }
    })
    this.containerObserver.observe(root, {
      childList: true,
      subtree: true,
      attributes: true,
      attributeFilter: [
        "data-a2ui-data",
        "data-a2ui-form-payload",
        "data-a2ui-incomplete",
        "data-a2ui-empty",
        "data-a2ui-rendered",
      ],
    })
    return () => this.cleanup()
  }

  /**
   * 清理所有渲染实例和 observer
   */
  public cleanup(): void {
    if (this.containerObserver) {
      this.containerObserver.disconnect()
      this.containerObserver = null
    }
  }
}