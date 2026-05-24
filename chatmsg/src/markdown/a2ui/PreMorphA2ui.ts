import { A2uiRender } from "../../shared/a2ui/A2uiRender"
import type { A2uiPipe } from "./A2uiPipe"

/**
 * morphdom 之前对临时 HTML 的预处理
 *
 * 两步操作：
 * 1) 为 marked 生成的 a2ui-form 容器（data-a2ui-id 为空）分配稳定位置索引 id
 *
 * 注意：不再将 ```a2ui 代码块或 plain/json 代码块中的 a2ui JSON 转为 a2ui 容器。
 * 只有预设表单（```a2ui-form）才走 a2ui 渲染管线。
 *
 * 关键设计：
 * - 用位置索引作为 id（如 a2ui-0, a2ui-1）
 * - 同位置的 a2ui 数据在每次流式更新中得到相同 id
 * - morphdom 通过 id 匹配 → 现有容器 data 属性被更新而不是被替换
 * - 不再产生重复容器
 */
export class PreMorphA2ui {
  /**
   * 统一为所有 a2ui 容器分配稳定位置索引 id
   *
   * 处理 a2ui-form（短标签）容器，为其分配位置索引 id，
   * 保证流式更新时按出现顺序匹配 morphdom。
   */
  static prepareTemp(temp: HTMLElement, a2ui: A2uiPipe): void {
    // Step 1: 为 marked 生成的、尚未分配 id 的容器写入位置索引 id
    const existingContainers = temp.querySelectorAll(
      ".markdown-a2ui-container, .markdown-a2ui-form-container",
    )
    let index = 0
    for (const el of existingContainers) {
      if (el instanceof HTMLElement) {
        const currentId = el.getAttribute("data-a2ui-id")
        if (!currentId || currentId === "") {
          el.setAttribute("data-a2ui-id", `a2ui-${index}`)
        }
        // 有 id 的容器（从上轮 morphdom 遗留的），也给它按位置排
        index++
      }
    }

    // Step 2: 转换未被 marked 捕获的 a2ui-form 代码块（优先匹配）
    const codeBlocks = temp.querySelectorAll("pre code")
    for (const codeBlock of codeBlocks) {
      // 跳过已被 a2ui 容器包裹的代码块
      const pre = codeBlock.parentElement
      if (pre?.parentElement?.classList.contains("markdown-a2ui-container")) continue
      if (!pre || !(pre instanceof HTMLPreElement)) continue

      const text = codeBlock.textContent || ""

      // 检查 ```a2ui-form 短标签代码块（唯一合法的 a2ui 入口）
      const a2uiFormMatch = text.match(/^```a2ui-form\n([\s\S]*)$/)
      if (a2uiFormMatch) {
        const payload = a2uiFormMatch[1].trim()
        const a2uiId = `a2ui-${index}`
        const escapedPayload = a2ui.escapeHtml(payload)
        const formContainer = document.createElement("div")
        formContainer.setAttribute("data-a2ui-id", a2uiId)
        formContainer.setAttribute("data-a2ui-form-payload", escapedPayload)
        formContainer.setAttribute("data-a2ui-incomplete", "true")
        formContainer.className = "markdown-a2ui-form-container"
        pre.parentElement?.replaceChild(formContainer, pre)
        index++
        continue
      }
    }
  }
}