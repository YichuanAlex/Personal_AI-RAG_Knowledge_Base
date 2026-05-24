import { A2uiRender } from "./A2uiRender"
import { A2uiDom } from "./A2uiDom"

/**
 * A2UI 表单统一渲染器
 *
 * 封装"拉模板 → 合并数据 → 写 DOM 属性 → 渲染"的标准流程，
 * 供 markdown 管线（expandFormContainer）和 SurfaceToolPart 共用。
 *
 * 使用示例：
 * ```ts
 * await A2uiFormRenderer.render({
 *   container: myDiv,
 *   formId: "illness_summary",
 *   initialData: { patientName: "张三" },
 *   surfaceIdFallback: "illness_summary",
 * })
 * ```
 */
export class A2uiFormRenderer {
  /**
   * 渲染 A2UI 表单到指定容器
   *
   * 步骤：
   * 1. 拉取模板（GET /a2ui-template/:formId）
   * 2. 合并 initialData 覆盖模板默认 data
   * 3. 写入容器 DOM 属性（data-a2ui-data, data-a2ui-id, data-a2ui-form-id 等）
   * 4. 解析模板 surfaceId 并写入 data-a2ui-surface-id
   * 5. 提取 sessionCtxParams / inputParams 并构建上下文（通过推理接口）
   * 6. 挂 loading spinner 后调 A2uiRender.renderContainer
   */
  static async render(options: {
    /** 目标 DOM 容器 */
    container: HTMLElement
    /** A2UI 表单模板 formId */
    formId: string
    /** 覆盖模板默认 data 的初始值 */
    initialData?: Record<string, unknown>
    /** surfaceId 回退值：模板不含 surfaceId 时使用 */
    surfaceIdFallback?: string
  }): Promise<void> {
    const { container, formId, initialData, surfaceIdFallback } = options

    // 1. 拉取模板
    let template: { formId: string; bundleId: string | null; content: any } | null = null
    try {
      template = await A2uiRender.fetchFormTemplate(formId)
    } catch (err) {
      container.appendChild(A2uiDom.createError(`A2UI 表单 '${formId}' 拉取失败: ${(err as Error).message}`))
      return
    }
    if (!template || !template.content) {
      container.appendChild(A2uiDom.createError(`A2UI 表单 '${formId}' 不存在`))
      return
    }

    // 2. 合并 data
    const merged = A2uiRender.mergeFormData(template.content, initialData)

    // 3. 写 DOM 属性
    const escapedData = JSON.stringify(merged)
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;")
    container.setAttribute("data-a2ui-data", escapedData)
    container.setAttribute("data-a2ui-id", formId)
    container.setAttribute("data-a2ui-form-id", formId)
    container.setAttribute("data-a2ui-template-mode", "remote-form")
    container.classList.add("markdown-a2ui-container")

    // 4. 解析并写入 surfaceId
    const tmplSurfaceId =
      typeof (template.content as any)?.surfaceId === "string"
        ? (template.content as any).surfaceId.trim()
        : ""
    if (tmplSurfaceId) {
      container.setAttribute("data-a2ui-surface-id", tmplSurfaceId)
    } else if (surfaceIdFallback) {
      container.setAttribute("data-a2ui-surface-id", surfaceIdFallback)
    }

    // 5. 提取上下文参数
    const sessionCtxParamEntries = A2uiRender.extractSessionCtxParams(template.content)
    const inputParams = A2uiRender.extractInputParams(template.content)
    const hasSessionCtxParams = Boolean(sessionCtxParamEntries && sessionCtxParamEntries.length > 0)
    const hasInputParams = Boolean(inputParams && inputParams.length > 0)

    if (hasSessionCtxParams || hasInputParams) {
      ;(container as any).__a2ui_raw_template = template.content
      ;(container as any).__a2ui_session_ctx = A2uiRender.buildSessionCtxFromAgentrt(sessionCtxParamEntries)
      ;(container as any).__a2ui_business_params = {}
      if (hasInputParams && inputParams) {
        try {
          ;(container as any).__a2ui_business_params = await A2uiRender.buildBusinessParamsViaReasoning(
            inputParams,
            formId,
          )
        } catch (err) {
          console.warn(`[A2UI] businessParams reasoning failed for form '${formId}': ${(err as Error).message}`)
          ;(container as any).__a2ui_business_params = {}
        }
      }
    } else {
      ;(container as any).__a2ui_raw_template = template.content
      ;(container as any).__a2ui_session_ctx = {}
      ;(container as any).__a2ui_business_params = {}
    }

    // 6. loading spinner + 渲染
    A2uiDom.ensureLoadingSpinner(container)
    await A2uiRender.renderContainer(container)
  }
}