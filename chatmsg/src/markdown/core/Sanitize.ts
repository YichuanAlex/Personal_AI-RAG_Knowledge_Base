import DOMPurify from "dompurify"

/**
 * Markdown 渲染后的 HTML 净化
 *
 * 注册 DOMPurify 钩子（外链 noopener）、提供与 marked 输出匹配的 sanitize 配置。
 *
 * 核心功能：
 * - 模块加载时安装 `afterSanitizeAttributes` 钩子
 * - 将富文本限制在安全标签/属性集内
 */
export class Sanitize {
  /** DOMPurify 配置：允许图表 data 属性、禁止 script/style */
  private static readonly config = {
    USE_PROFILES: { html: true, mathMl: true },
    SANITIZE_NAMED_PROPS: true,
    FORBID_TAGS: ["style"],
    FORBID_CONTENTS: ["style", "script"],
    ALLOW_DATA_ATTR: true,
    ALLOWED_ATTR: [
      "href",
      "target",
      "rel",
      "title",
      "data-chart-type",
      "data-chart-data",
      "data-chart-id",
      "class",
      "data-a2ui-id",
      "data-a2ui-data",
      "data-a2ui-incomplete",
      "data-a2ui-empty",
      "data-a2ui-rendered",
      "data-a2ui-surface-id",
    ],
  }

  private static hooksInstalled = false

  /**
   * 外链统一新开标签页，并补齐 rel=noopener noreferrer
   */
  private static installHooks(): void {
    if (Sanitize.hooksInstalled) return
    if (typeof window === "undefined" || !DOMPurify.isSupported) return
    DOMPurify.addHook("afterSanitizeAttributes", (node: Element) => {
      if (!(node instanceof HTMLAnchorElement)) return
      const href = node.getAttribute("href") ?? ""
      if (!href || href.startsWith("#") || /^javascript:/i.test(href)) return
      if (!node.classList.contains("external-link") && !/^https?:\/\//i.test(href) && !href.startsWith("//")) return

      node.setAttribute("target", "_blank")
      const rel = node.getAttribute("rel") ?? ""
      const set = new Set(rel.split(/\s+/).filter(Boolean))
      set.add("noopener")
      set.add("noreferrer")
      node.setAttribute("rel", Array.from(set).join(" "))
    })
    Sanitize.hooksInstalled = true
  }

  static {
    Sanitize.installHooks()
  }

  /**
   * 净化 marked 输出的 HTML；不支持 DOMPurify 时返回空串
   *
   * @param html - 原始 HTML 字符串
   * @returns 净化后的 HTML
   */
  static sanitize(html: string): string {
    if (!DOMPurify.isSupported) return ""
    return DOMPurify.sanitize(html, Sanitize.config)
  }
}
