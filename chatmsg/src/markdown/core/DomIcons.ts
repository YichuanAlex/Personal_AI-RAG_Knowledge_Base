/**
 * Markdown 增强 DOM 内联 SVG 图标
 *
 * 为表格工具栏、复制按钮等创建与 design system 对齐的 `data-component=icon` 节点。
 */
export class DomIcons {
  /** 各按钮使用的 SVG 片段：默认 viewBox `0 0 20 20`（stroke）；Excel / PDF 为 `0 0 1024 1024`（fill），创建时传入 {@link DomIcons.createIcon} 的 `viewBox` 选项 */
  private static readonly paths = {
    copy: '<path d="M6.2513 6.24935V2.91602H17.0846V13.7493H13.7513M13.7513 6.24935V17.0827H2.91797V6.24935H13.7513Z" stroke="currentColor" stroke-linecap="round"/>',
    check: '<path d="M5 11.9657L8.37838 14.7529L15 5.83398" stroke="currentColor" stroke-linecap="square"/>',
    maximize:
      '<path d="M4 7V3H8M16 7V3h-4M4 13v4h4M16 13v4h-4" stroke="currentColor" stroke-linecap="square" fill="none"/>',
    minimize:
      '<path d="M7 4H3v4M13 4h4v4M7 16H3v-4M13 16h4v-4" stroke="currentColor" stroke-linecap="square" fill="none"/>',
    excel:
      '<path fill="currentColor" d="M854.6 288.6L639.4 73.4c-6-6-14.1-9.4-22.6-9.4H192c-17.7 0-32 14.3-32 32v832c0 17.7 14.3 32 32 32h640c17.7 0 32-14.3 32-32V311.3c0-8.5-3.4-16.7-9.4-22.7zM790.2 326H602V137.8L790.2 326zm1.8 562H232V136h302v216c0 23.2 18.8 42 42 42h216v494zM514.1 580.1l-61.8-102.4c-2.2-3.6-6.1-5.8-10.3-5.8h-38.4c-2.3 0-4.5 0.6-6.4 1.9-5.6 3.5-7.3 10.9-3.7 16.6l82.3 130.4-83.4 132.8c-1.2 1.9-1.8 4.1-1.8 6.4 0 6.6 5.4 12 12 12h34.5c4.2 0 8-2.2 10.2-5.7L510 664.8l62.3 101.4c2.2 3.6 6.1 5.7 10.2 5.7H620c2.3 0 4.5-0.7 6.5-1.9 5.6-3.6 7.2-11 3.6-16.6l-84-130.4 85.3-132.5c1.2-1.9 1.9-4.2 1.9-6.5 0-6.6-5.4-12-12-12h-35.7c-4.2 0-8.1 2.2-10.3 5.8l-61.2 102.3z"/>',
    pdf:
      '<path fill="currentColor" d="M424 476c-4.4 0-8 3.6-8 8v276c0 4.4 3.6 8 8 8h32.5c4.4 0 8-3.6 8-8v-95.5h63.3c59.4 0 96.2-38.9 96.2-94.1 0-54.5-36.3-94.3-96-94.3H424zm150.6 94.3c0 43.4-26.5 54.3-71.2 54.3h-38.9V516.2h56.2c33.8 0 53.9 19.7 53.9 54.1zM854.6 288.6L639.4 73.4c-6-6-14.1-9.4-22.6-9.4H192c-17.7 0-32 14.3-32 32v832c0 17.7 14.3 32 32 32h640c17.7 0 32-14.3 32-32V311.3c0-8.5-3.4-16.7-9.4-22.7zM790.2 326H602V137.8L790.2 326zm1.8 562H232V136h302v216c0 23.2 18.8 42 42 42h216v494z"/>',
  }

  /**
   * @param name - 内置图标键
   * @returns SVG path 字符串
   */
  static path(name: keyof typeof DomIcons.paths): string {
    return DomIcons.paths[name]
  }

  /**
   * 创建带 `data-slot` 的图标根节点
   *
   * @param path - SVG innerHTML（path 等元素）
   * @param slot - data-slot 值
   * @param options - `viewBox` 非默认 `0 0 20 20` 时用于填充类图标（如 1024 资源图标）
   */
  static createIcon(path: string, slot: string, options?: { viewBox?: string }): HTMLElement {
    const icon = document.createElement("div")
    icon.setAttribute("data-component", "icon")
    icon.setAttribute("data-size", "small")
    icon.setAttribute("data-slot", slot)
    const svg = document.createElementNS("http://www.w3.org/2000/svg", "svg")
    svg.setAttribute("data-slot", "icon-svg")
    svg.setAttribute("viewBox", options?.viewBox ?? "0 0 20 20")
    svg.setAttribute("aria-hidden", "true")
    if (options?.viewBox) {
      svg.setAttribute("fill", "currentColor")
    } else {
      svg.setAttribute("fill", "none")
    }
    svg.innerHTML = path
    icon.appendChild(svg)
    return icon
  }
}
