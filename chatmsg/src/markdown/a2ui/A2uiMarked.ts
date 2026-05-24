import type { MarkedExtension } from "../../shared/types/a2ui"

function escapeHtmlImpl(text: string): string {
  if (typeof document === "undefined") {
    return text
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;")
      .replace(/'/g, "&#39;")
  }
  const div = document.createElement("div")
  div.textContent = text
  return div.innerHTML.replace(/"/g, "&quot;").replace(/'/g, "&#39;")
}

function getMarkedExtensionImpl(escapeHtmlFn: (text: string) => string): MarkedExtension {
  return {
    extensions: [
      {
        name: "a2ui-form",
        level: "block",
        start: (src: string) => src.match(/^```a2ui-form\n/)?.index,
        tokenizer: (src: string) => {
          // 闭合的 a2ui-form 代码块：```a2ui-form\n{JSON or formId}\n```
          const completeRule = /^```a2ui-form\n([\s\S]*?)\n```/
          // 流式未闭合：```a2ui-form\n{...
          const incompleteRule = /^```a2ui-form\n([\s\S]*)$/

          const completeMatch = completeRule.exec(src)
          if (completeMatch) {
            const data = completeMatch[1].trim()
            return { type: "a2ui-form", raw: completeMatch[0], data }
          }

          const incompleteMatch = incompleteRule.exec(src)
          if (incompleteMatch) {
            const data = incompleteMatch[1].trim()
            return { type: "a2ui-form", raw: incompleteMatch[0], data, incomplete: true }
          }
        },
        renderer: (token: any) => {
          const escapedPayload = escapeHtmlFn(token.data)
          const isEmpty = !token.data || token.data.trim() === ""
          const incomplete = token.incomplete === true
          // 真正的 formId 解析与模板拉取放到 A2uiRender，markup 阶段只负责把 payload 透传
          return (
            `<div data-a2ui-id="" data-a2ui-form-payload="${escapedPayload}" class="markdown-a2ui-form-container"` +
            `${isEmpty ? ' data-a2ui-empty="true"' : ""}${incomplete ? ' data-a2ui-incomplete="true"' : ""}` +
            `></div>`
          )
        },
      },
      {
        name: "a2ui-surface",
        level: "block",
        start: (src: string) => src.match(/^<a2ui-surface\s/)?.index,
        tokenizer: (src: string) => {
          const rule = /^<a2ui-surface\s+surfaceId="([^"]+)"\s*\/?>/
          const match = rule.exec(src)
          if (match) {
            return { type: "a2ui-surface", raw: match[0], surfaceId: match[1] }
          }
        },
        renderer: (token: any) => {
          const escapedPayload = escapeHtmlFn(token.surfaceId)
          return (
            `<div data-a2ui-id="" data-a2ui-form-payload="${escapedPayload}" ` +
            `class="markdown-a2ui-form-container"></div>`
          )
        },
      },
    ],
  }
}

/**
 * A2UI Markdown 扩展门面
 *
 * 负责统一暴露 a2ui markdown 扩展相关能力。
 *
 * 历史包袱：
 * 早期曾提供 `convertA2uiCodeBlocks` 直接处理代码块并以 `Math.random()` 生成 id，
 * 但该接口无任何调用方且 id 不稳定（流式更新时会产生重复容器）。已移除该方法，
 * 所有 ```a2ui / ```a2ui-form 块统一由 `PreMorphA2ui.prepareTemp` 按位置索引分配 id。
 */
export class A2uiMarked {
  static escapeHtml(text: string): string {
    return escapeHtmlImpl(text)
  }

  static getMarkedExtension(escapeHtmlFn: (text: string) => string): MarkedExtension {
    return getMarkedExtensionImpl(escapeHtmlFn)
  }
}