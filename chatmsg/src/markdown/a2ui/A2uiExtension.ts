import { A2uiMarked } from "./A2uiMarked"

const escapeHtmlFn = A2uiMarked.escapeHtml

/**
 * Markdown A2UI marked 扩展
 */
export class A2uiExtension {
  /**
   * @returns 供 `marked.use(...)` 注册的扩展
   */
  static get() {
    return A2uiMarked.getMarkedExtension(escapeHtmlFn)
  }
}