import { A2uiDom } from "./A2uiDom"
import { A2uiChannelLock, type A2uiChannel } from "./A2uiChannelLock"
import { A2uiHttpConfig, buildA2uiBackendUrl, a2uiFetch } from "./A2uiHttpConfig"
import { getA2uiSurfaceStore, getA2uiResolvedSurfaceIds } from "./a2uiSurfaceStoreBridge"
import {
  A2UI_ACTION_AGENT_RELY_ANSWER_KEY,
  type A2uiInputParam,
  type A2uiActionCallback,
  type A2uiParamEntry,
  type A2uiParamItemField,
} from "../types/a2ui"

/**
 * A2UI 核心渲染逻辑
 *
 * 负责找到所有 a2ui 容器、解析 JSON、用 win-design-a2ui-vue 渲染。
 *
 * 支持两种 JSON 格式：
 * 1. 标准 A2uiMessage — {"version": "v0.9", "createSurface/updateComponents": {...}}
 * 2. 简化组件定义 — {"components": [...], "data": {...}}（mdt-agt 模板格式）
 */
export class A2uiRender {
  /**
   * 剥离 JSON 文本中的注释（单行 // 和多行块注释）
   *
   * Agent/模板输出的 A2UI JSON 可能带注释（如 // Step 1），
   * 标准 JSON.parse 不支持注释，需先清除。
   * 采用逐字符扫描，正确处理字符串内的伪注释（如 url 中含 //）。
   */
  static stripJsonComments(text: string): string {
    let result = ""
    let i = 0
    let inString = false
    let stringChar = ""
    const len = text.length

    while (i < len) {
      const ch = text[i]

      // 字符串内：直接复制，不处理注释语法
      if (inString) {
        result += ch
        if (ch === stringChar && text[i - 1] !== "\\") {
          inString = false
        } else if (ch === "\\" && i + 1 < len) {
          i++
          result += text[i]
        }
        i++
        continue
      }

      // 进入字符串
      if (ch === '"' || ch === "'") {
        inString = true
        stringChar = ch
        result += ch
        i++
        continue
      }

      // 单行注释 //
      if (ch === "/" && i + 1 < len && text[i + 1] === "/") {
        // 跳过到行尾
        while (i < len && text[i] !== "\n") i++
        continue
      }

      // 多行注释 /* */
      if (ch === "/" && i + 1 < len && text[i + 1] === "*") {
        i += 2
        while (i < len && !(text[i] === "*" && i + 1 < len && text[i + 1] === "/")) i++
        i += 2 // skip closing */
        continue
      }

      result += ch
      i++
    }
    return result
  }

  /**
   * 解析 A2UI JSON 文本（自动剥离注释后解析）
   *
   * LLM 流式输出时可能产生不匹配的括号（如缺少闭合的 `}` 或 `]`），
   * 此方法会先尝试直接解析，失败后自动补齐缺失的闭合括号再重试。
   */
  static parseA2uiJson(text: string): any {
    const cleaned = A2uiRender.stripJsonComments(text)
    try {
      return JSON.parse(cleaned)
    } catch {
      // LLM 流式输出时常见问题：嵌套的 } 与 ] 合并导致中间缺失 }
      // 例如 "...value":{"path":"/x"}]}}}}" 应为 "...value":{"path":"/x"}}]}}}}"
      // 修复策略：在 }] 位置尝试插入 }，逐个尝试直到 JSON 可解析
      const fixed = A2uiRender.fixMismatchedBrackets(cleaned)
      try {
        return JSON.parse(fixed)
      } catch {
        const balanced = A2uiRender.balanceBrackets(fixed)
        return JSON.parse(balanced)
      }
    }
  }

  /**
   * 修复 JSON 中 LLM 流式输出导致的括号缺失问题
   *
   * LLM 流式输出时常见问题：嵌套的 } 与 ] 被合并，导致中间缺失 }。
   * 例如 "...value":{"path":"/x"}]}}}}" 应为 "...value":{"path":"/x"}}]}}}}"
   * （缺失了一个 }，使 } 和 ] 紧邻）
   *
   * 策略：在每处 } 与 ] 紧邻的位置（即 }] 模式）尝试插入 }，
   * 如果插入后 JSON 能成功解析则返回修复结果。
   * 只尝试 }] 出现的位置，避免全量遍历的性能问题。
   */
  private static fixMismatchedBrackets(text: string): string {
    // 找到所有 }] 出现的位置，依次尝试在这些位置插入 }
    let searchFrom = 0
    while (true) {
      const idx = text.indexOf("}]", searchFrom)
      if (idx === -1) break
      // 在 ] 之前插入 }
      const candidate = text.substring(0, idx + 1) + "}" + text.substring(idx + 1)
      try {
        JSON.parse(candidate)
        return candidate
      } catch {
        // 此位置不对，继续尝试下一个 }]
      }
      searchFrom = idx + 2
    }
    return text // 没有修复成功，返回原文本
  }

  /**
   * 修复 JSON 文本中不匹配的括号
   *
   * 遍历文本，统计未闭合的 `{` 和 `[`，在末尾补齐缺失的 `}` 和 `]`。
   * 字符串内的括号不计入统计。
   */
  private static balanceBrackets(text: string): string {
    let openBraces = 0
    let openBrackets = 0
    let inString = false
    let stringChar = ""

    for (let i = 0; i < text.length; i++) {
      const ch = text[i]

      if (inString) {
        if (ch === stringChar && text[i - 1] !== "\\") {
          inString = false
        } else if (ch === "\\" && i + 1 < text.length) {
          i++ // skip escaped char
        }
        continue
      }

      if (ch === '"' || ch === "'") {
        inString = true
        stringChar = ch
        continue
      }

      if (ch === "{") openBraces++
      else if (ch === "}") openBraces--
      else if (ch === "[") openBrackets++
      else if (ch === "]") openBrackets--
    }

    // 补齐缺失的闭合括号
    let suffix = ""
    while (openBrackets > 0) {
      suffix += "]"
      openBrackets--
    }
    while (openBraces > 0) {
      suffix += "}"
      openBraces--
    }
    return text + suffix
  }

  /**
   * 检查 JSON 是否可解析为完整 A2UI 数据
   */
  static isA2uiDataComplete(data: string): boolean {
    try {
      const parsed = A2uiRender.parseA2uiJson(A2uiRender.unescapeHtml(data))
      // 标准消息格式
      if (parsed.version && (parsed.createSurface || parsed.updateComponents || parsed.updateDataModel)) return true
      // 简化组件格式
      if (Array.isArray(parsed.components) && parsed.components.length > 0) return true
      return false
    } catch {
      return false
    }
  }

  /**
   * 反转义 HTML（data-a2ui-data 属性值是 escaped 的）
   */
  static unescapeHtml(text: string): string {
    return text
      .replace(/&amp;/g, "&")
      .replace(/&lt;/g, "<")
      .replace(/&gt;/g, ">")
      .replace(/&quot;/g, '"')
      .replace(/&#39;/g, "'")
  }

  /**
   * 将原始 JSON 转换为标准 A2uiMessage 数组
   *
   * 如果输入已是标准格式则直接返回；
   * 如果是简化组件格式（components + data），包装为 UpdateComponentsMessage。
   */
  static normalizeToMessages(rawJson: any, surfaceId: string): any[] {
    // 已经是标准 A2uiMessage 格式
    if (rawJson.version && (rawJson.createSurface || rawJson.updateComponents || rawJson.updateDataModel)) {
      const messages: any[] = []
      // createSurface 中的 components 需拆分为 updateComponents 消息
      // 因为 MessageProcessor.processMessages 处理 createSurface 时不会解析 components
      if (rawJson.createSurface) {
        const cs = rawJson.createSurface
        const actualSurfaceId = cs.surfaceId ?? surfaceId
        // 先发送 createSurface（不含 components）
        messages.push({
          version: rawJson.version,
          createSurface: {
            surfaceId: actualSurfaceId,
            name: cs.name,
          },
        })
        // 再发送 updateComponents（含 components）
        if (Array.isArray(cs.components) && cs.components.length > 0) {
          messages.push({
            version: rawJson.version,
            updateComponents: {
              surfaceId: actualSurfaceId,
              components: cs.components,
            },
          })
        }
        // createSurface 中的 data 需拆分为 updateDataModel 消息
        if (cs.data && typeof cs.data === "object") {
          for (const [path, value] of Object.entries(cs.data)) {
            messages.push({
              version: rawJson.version,
              updateDataModel: {
                surfaceId: actualSurfaceId,
                path,
                value,
              },
            })
          }
        }
      }
      // 其他标准消息（updateComponents、updateDataModel）直接加入
      if (rawJson.updateComponents) {
        messages.push({ version: rawJson.version, updateComponents: rawJson.updateComponents })
      }
      if (rawJson.updateDataModel) {
        messages.push({ version: rawJson.version, updateDataModel: rawJson.updateDataModel })
      }
      return messages
    }

    // 简化组件格式 → 包装为 UpdateComponentsMessage + UpdateDataModel
    const messages: any[] = []
    if (Array.isArray(rawJson.components)) {
      messages.push({
        version: "v0.9",
        updateComponents: {
          surfaceId,
          components: rawJson.components,
        },
      })
    }
    if (rawJson.data && typeof rawJson.data === "object") {
      for (const [path, value] of Object.entries(rawJson.data)) {
        messages.push({
          version: "v0.9",
          updateDataModel: {
            surfaceId,
            path,
            value,
          },
        })
      }
    }
    return messages
  }

  /**
   * 解析容器所属的"通道"和"turn id"
   *
   * 由 MarkdownView 把 `data-message-id` / `data-part-type` 透出到根 DOM 上，
   * 渲染时回溯查找；找不到时返回 unknown / 空 turn id（lock 会以 unknown turn 处理：
   * 不持锁、不互斥）。
   */
  static resolveChannel(container: HTMLElement): { messageId: string; channel: A2uiChannel } {
    const root = container.closest<HTMLElement>("[data-message-id]")
    const messageId = root?.dataset?.messageId ?? ""
    const partType = root?.dataset?.partType ?? "unknown"
    let channel: A2uiChannel
    switch (partType) {
      case "reasoning":
      case "text":
      case "tool":
        channel = partType
        break
      default:
        channel = "unknown"
    }
    return { messageId, channel }
  }

  /** 把容器降级为提示性占位（被通道锁拒绝时使用） */
  static markChannelDowngrade(container: HTMLElement, owner: A2uiChannel | null): void {
    container.setAttribute("data-a2ui-rendered", "true")
    container.setAttribute("data-a2ui-channel-downgraded", "true")
    container.classList.add("markdown-a2ui-downgrade")
    A2uiDom.releaseLoadingSpinner(container)

    const existingDowngrade = container.querySelector(".markdown-a2ui-downgrade-tip")
    if (existingDowngrade) return

    const tip = document.createElement("div")
    tip.className = "markdown-a2ui-downgrade-tip"
    tip.style.padding = "8px 12px"
    tip.style.borderRadius = "6px"
    tip.style.background = "#fff7ed"
    tip.style.color = "#9a3412"
    tip.style.fontSize = "12px"
    tip.style.lineHeight = "1.5"
    tip.textContent = `已折叠：本轮 a2ui 表单已在「${owner ?? "其他"}」通道渲染，重复块被降级展示。`
    container.appendChild(tip)
  }

  /**
   * 渲染单个 a2ui 容器
   *
   * 解析 JSON → MessageProcessor 处理 → 创建 Vue app 挂载 A2UISurface
   *
   * 通道锁约束：每条 assistant turn（messageId）只允许一个通道渲染 a2ui，
   * 后续违约容器会被 `markChannelDowngrade` 静音。
   */
  static async renderContainer(container: HTMLElement): Promise<void> {
    const isIncomplete = container.getAttribute("data-a2ui-incomplete") === "true"
    const isEmpty = container.getAttribute("data-a2ui-empty") === "true"
    if (isIncomplete || isEmpty) return

    const { messageId, channel } = A2uiRender.resolveChannel(container)
    if (messageId) {
      const lock = A2uiChannelLock.acquire(messageId, channel)
      if (!lock.acquired) {
        A2uiRender.markChannelDowngrade(container, lock.owner)
        return
      }
    }

    // 已渲染的容器需要检查是否为空渲染（组件数为 0）
    // 如果是空渲染，允许重新渲染以获取完整数据
    const isRendered = container.getAttribute("data-a2ui-rendered") === "true"
    if (isRendered) {
      const processor = (container as any).__a2ui_processor
      if (processor) {
        const surfaces = processor.getSurfaces()
        let hasComponents = false
        for (const [, s] of surfaces) {
          const count = s.components instanceof Map ? s.components.size : (typeof s.components === "object" ? Object.keys(s.components).length : 0)
          if (count > 0 || s.componentTree) {
            hasComponents = true
            break
          }
        }
        if (hasComponents) return // 已渲染且有内容，不重复渲染
        // 空渲染，清除后重新渲染
        container.setAttribute("data-a2ui-rendered", "")
        const existingError = container.querySelector(".markdown-a2ui-error")
        if (existingError) existingError.remove()
      } else {
        return // 无 processor 也无法重新渲染
      }
    }

    const dataAttr = container.getAttribute("data-a2ui-data")
    const a2uiId = container.getAttribute("data-a2ui-id")
    if (!dataAttr || !a2uiId) return

    const unescaped = A2uiRender.unescapeHtml(dataAttr)
    let rawJson: any
    try {
      rawJson = A2uiRender.parseA2uiJson(unescaped)
    } catch (e) {
      A2uiDom.releaseLoadingSpinner(container)
      container.appendChild(A2uiDom.createError(`A2UI JSON 解析失败: ${(e as Error).message}`))
      return
    }

    if (!rawJson) {
      A2uiDom.releaseLoadingSpinner(container)
      container.appendChild(A2uiDom.createError("A2UI 数据为空"))
      return
    }

    // 清除 loading spinner
    await A2uiDom.waitSpinnerMinDuration(container)

    // 清除已有渲染内容（如有）
    const existingContent = container.querySelector(".markdown-a2ui-content")
    if (existingContent) existingContent.remove()
    const existingApp = (container as any).__a2ui_app
    if (existingApp) {
      existingApp.unmount()
      ;(container as any).__a2ui_app = null
    }

    // 动态导入 win-design-a2ui-vue，避免在非 a2ui 场景加载
    const a2uiVue = await import("win-design-a2ui-vue")
    const { createApp, h, ref, watchEffect } = await import("vue")
    const winDesignNext = await import("win-design-next")
    const winDesignAi = await import("win-design-ai")

    // 创建渲染 wrapper
    const renderDiv = document.createElement("div")
    renderDiv.className = "markdown-a2ui-content"
    container.appendChild(renderDiv)

    // 创建 Vue app，确保渲染层与消息处理层共享同一个 MessageProcessor 实例
    let mountedProcessor: any = null
    const app = createApp({
      setup() {
        const processor = a2uiVue.useMessageProcessor()
        mountedProcessor = processor

        a2uiVue.provideA2UI({
          catalog: a2uiVue.DEFAULT_CATALOG,
          theme: {},
        })

        // 检测模板模式：如果容器标记了 data-a2ui-template-mode=remote-form，
        // 使用 processMessages2 路径（传入 sessionCtx、原始模板 JSON 和 actionCallback）
        const isTemplateMode = container.getAttribute("data-a2ui-template-mode") === "remote-form"

        // 模板模式下的权威 surfaceId：优先 DOM 持久化的 data-a2ui-surface-id，
        // 其次 rawTemplate.surfaceId；都缺失时退回 pickPrimarySurfaceId 启发式
        const templateSurfaceId = isTemplateMode
          ? (() => {
              const fromAttr = container.getAttribute("data-a2ui-surface-id")
              if (typeof fromAttr === "string" && fromAttr.trim()) return fromAttr.trim()
              const rawTpl = (container as any).__a2ui_raw_template ?? rawJson
              const fromTemplate = (rawTpl as any)?.surfaceId
              if (typeof fromTemplate === "string" && fromTemplate.trim()) return fromTemplate.trim()
              return null
            })()
          : null

        if (isTemplateMode && typeof processor.processMessages2 === "function") {
          const sessionCtx = (container as any).__a2ui_session_ctx ?? {}
          const businessParams = (container as any).__a2ui_business_params ?? {}
          const rawTemplate = (container as any).__a2ui_raw_template ?? rawJson
          const actionCallback = A2uiRender.createActionCallback(container, processor)
          processor.processMessages2(sessionCtx, businessParams, rawTemplate, actionCallback)
        } else {
          // 普通路径：使用 processMessages
          const messages = A2uiRender.normalizeToMessages(rawJson, a2uiId)
          processor.processMessages(messages)
        }

        const surfaceIdRef = ref<string | null>(null)
        const surfaceRef = ref<any>(null)
        const isQuestionSurfaceRef = ref(false)

        // 用 watchEffect 自动追踪 reactive surfaces Map 的增删改；
        // 这样 processor.clearSurfaces(surfaceId) 之后 surfaceRef 会自动置 null，
        // A2UISurface 的 v-if 失效，表单从 DOM 消失。
        watchEffect(() => {
          const surfaces = processor.getSurfaces()
          const selectedSurfaceId = templateSurfaceId ?? A2uiRender.pickPrimarySurfaceId(processor, a2uiId)
          const selectedSurface: any = selectedSurfaceId ? surfaces.get(selectedSurfaceId) : null

          surfaceIdRef.value = selectedSurfaceId
          surfaceRef.value = selectedSurface ?? null
          isQuestionSurfaceRef.value = (selectedSurface?.name?.startsWith?.("question:") ?? false) === true
        })

        // 注册事件处理器
        // - question surface: submit_answer → POST /interact/:requestID/reply, dismiss_question → POST /interact/:requestID/reject
        // - 非 question surface: event.resolve([]) 直接放行
        processor.onEvent((event: any) => {
          const eventName = event?.message?.userAction?.name ?? event?.message?.userAction?.sourceComponentId
          const eventSurfaceId = event?.message?.userAction?.surfaceId ?? surfaceIdRef.value

          if (isQuestionSurfaceRef.value && eventSurfaceId) {
            const context = event?.message?.userAction?.context ?? {}
            if (eventName === "dismiss_question") {
              // 用户拒绝回答
              A2uiRender.postSurfaceReject(eventSurfaceId)
                .then(() => event.resolve([]))
                .catch((err) => event.reject(err))
            } else {
              // submit_answer 或其他 action → 提交答案
              A2uiRender.postSurfaceReply(eventSurfaceId, context)
                .then(() => {
                  event.resolve([])
                  // 禁用交互组件（本地更新）
                  A2uiRender.disableQuestionSurface(processor, eventSurfaceId)
                })
                .catch((err) => event.reject(err))
            }
          } else {
            // 非 question surface → 直接放行
            event.resolve([])
          }
        })

        return () =>
          h(a2uiVue.A2UISurface, {
            key: surfaceIdRef.value ?? new Date()+"",
            surfaceId: surfaceIdRef.value,
            surface: surfaceRef.value ?? null,
          })
      },
    })
    app.use(winDesignNext)
    app.use(winDesignAi)
    app.mount(renderDiv)

    container.setAttribute("data-a2ui-rendered", "true")
    ;(container as any).__a2ui_app = app
    ;(container as any).__a2ui_processor = mountedProcessor
  }

  /**
   * 处理容器中所有未渲染的 a2ui 容器
   *
   * 同时扫描 a2ui-form 短标签容器（场景①），把它们就地"展开"成标准 a2ui 容器后再渲染。
   */
  static async processAllContainers(root: HTMLDivElement): Promise<void> {
    await A2uiRender.processFormContainers(root)

    const containers = root.querySelectorAll(".markdown-a2ui-container")
    for (const el of containers) {
      if (el instanceof HTMLElement) {
        const isIncomplete = el.getAttribute("data-a2ui-incomplete") === "true"
        if (isIncomplete) continue
        // 不在这里跳过已渲染的容器——renderContainer 内部会检查是否为空渲染并决定是否重新渲染
        await A2uiRender.renderContainer(el)
      }
    }
  }

  /** 扫描容器树中的所有 a2ui-form 容器，把它们就地展开为标准 a2ui 容器 */
  static async processFormContainers(root: HTMLDivElement): Promise<void> {
    const containers = root.querySelectorAll(".markdown-a2ui-form-container")
    for (const el of containers) {
      if (!(el instanceof HTMLElement)) continue
      if (el.getAttribute("data-a2ui-rendered") === "true") continue
      if (
        el.getAttribute("data-a2ui-incomplete") === "true" &&
        !A2uiRender.isLenientFormPayloadExpandable(el)
      ) {
        continue
      }
      await A2uiRender.expandFormContainer(el)
    }
  }

  /**
   * 把单个 a2ui-form 容器原地展开为标准 a2ui 容器
   *
   * 步骤：解析 payload → 拉取模板 → 从 sessionCtxParams 构建 sessionCtx、
   * 从 loadEventHandler.inputParams 经推理构建 businessParams →
   * 标记模板模式 → 写入 data-a2ui-data + 切 class，
   * 然后委托 renderContainer 完成实际的 mount。
   *
   * 若模板含非空 sessionCtxParams、非空 loadEventHandler.inputParams 或非空 sessionCtxOutParams，
   * 进入模板模式：sessionCtx 仅来自 sessionStorage.agentrt；
   * businessParams 为推理得到的 name→value；供 processMessages2 使用。
   * action 成功时按 sessionCtxOutParams 将 data 中深度匹配到的值回写 sessionStorage.agentrt。
   */
  static async expandFormContainer(container: HTMLElement): Promise<void> {
    const payloadAttr = container.getAttribute("data-a2ui-form-payload")
    if (!payloadAttr) return

    const payloadText = A2uiRender.unescapeHtml(payloadAttr)
    let parsed = A2uiRender.tryParseFormPayloadLenient(payloadText)
    if (!parsed) {
      A2uiDom.releaseLoadingSpinner(container)
      let msg = "A2UI 表单 payload 无法解析"
      try {
        A2uiRender.parseFormPayload(payloadText)
      } catch (err) {
        msg = `A2UI 表单 payload 解析失败: ${(err as Error).message}`
      }
      container.appendChild(A2uiDom.createError(msg))
      return
    }

    const { formId, data } = parsed
    A2uiDom.ensureLoadingSpinner(container)

    let template: { formId: string; bundleId: string | null; content: any } | null = null
    try {
      template = await A2uiRender.fetchFormTemplate(formId)
    } catch (err) {
      A2uiDom.releaseLoadingSpinner(container)
      container.appendChild(A2uiDom.createError(`A2UI 表单 '${formId}' 拉取失败: ${(err as Error).message}`))
      return
    }
    if (!template || !template.content) {
      A2uiDom.releaseLoadingSpinner(container)
      container.appendChild(A2uiDom.createError(`A2UI 表单 '${formId}' 不存在`))
      return
    }

    // 历史会话重载：若该 surface 已回复/已拒绝，不再渲染表单
    const templateSurfaceId =
      typeof template.content?.surfaceId === "string" && template.content.surfaceId.trim()
        ? template.content.surfaceId.trim()
        : ""
    if (templateSurfaceId && getA2uiResolvedSurfaceIds().has(templateSurfaceId)) {
      A2uiDom.releaseLoadingSpinner(container)
      container.setAttribute("data-a2ui-rendered", "true")
      return
    }

    const merged = A2uiRender.mergeFormData(template.content, data)
    const newDataText = JSON.stringify(merged)
    const escaped = newDataText
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;")
      .replace(/'/g, "&#39;")

    container.setAttribute("data-a2ui-data", escaped)
    container.setAttribute("data-a2ui-form-id", formId)
    container.removeAttribute("data-a2ui-form-payload")
    container.classList.remove("markdown-a2ui-form-container")
    container.classList.add("markdown-a2ui-container")

    const sessionCtxParamEntries = A2uiRender.extractSessionCtxParams(template.content)
    const sessionCtxOutParamEntries = A2uiRender.extractSessionCtxOutParams(template.content)
    const inputParams = A2uiRender.extractInputParams(template.content)
    const hasSessionCtxParams = Boolean(sessionCtxParamEntries && sessionCtxParamEntries.length > 0)
    const hasSessionCtxOutParams = Boolean(sessionCtxOutParamEntries && sessionCtxOutParamEntries.length > 0)
    const hasInputParams = Boolean(inputParams && inputParams.length > 0)
    if (hasSessionCtxParams || hasInputParams || hasSessionCtxOutParams) {
      container.setAttribute("data-a2ui-template-mode", "remote-form")
      // 持久化模板 surfaceId 到 DOM，使后续 renderContainer / action 回调直取自模板，
      // 避免 DOM 位置索引（data-a2ui-id）与处理器实际 key 错位
      const tmplSurfaceId =
        typeof (template.content as any)?.surfaceId === "string"
          ? (template.content as any).surfaceId.trim()
          : ""
      if (tmplSurfaceId) {
        container.setAttribute("data-a2ui-surface-id", tmplSurfaceId)
      }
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

      // 将 payload data 中与 sessionCtxParams 同名的值补充进 sessionCtx
      // （LLM 在调用工具时可能通过 data 参数传入已知的业务参数）
      if (data && typeof data === "object") {
        const sessionCtx = (container as any).__a2ui_session_ctx as Record<string, unknown>
        if (sessionCtx) {
          for (const [k, v] of Object.entries(data as Record<string, unknown>)) {
            const current = sessionCtx[k]
            if (v != null && String(v).trim() && (current == null || String(current).trim() === "")) {
              sessionCtx[k] = v
            }
          }
          ;(container as any).__a2ui_session_ctx = sessionCtx
        }
      }
    }

    // 来自流式 / 残缺 fence 的 incomplete 标记会阻止 renderContainer；展开成功后 payload 已可信
    container.removeAttribute("data-a2ui-incomplete")
    container.removeAttribute("data-a2ui-empty")
    await A2uiRender.renderContainer(container)
  }

  /**
   * 去掉 LLM 偶发少写反引号、未闭合 fence 残留在 payload 尾部的杂质，再参与解析。
   */
  private static sanitizeA2uiFormPayloadDebris(text: string): string {
    let s = text.trimEnd()
    for (let i = 0; i < 6; i++) {
      const next = s
        .replace(/\n`{1,3}\s*$/u, "")
        .replace(/`{1,2}$/u, "")
        .trimEnd()
      if (next === s) break
      s = next
    }
    return s.trim()
  }

  /**
   * 先严格解析；失败则去掉尾部 fence 碎片后重试（解决 ``` 少写一个 ` 等导致的 JSON 尾部污染）。
   */
  static tryParseFormPayloadLenient(text: string): { formId: string; data?: Record<string, unknown> } | null {
    const trimmed = text.trim()
    if (!trimmed) return null
    const candidates = [trimmed, A2uiRender.sanitizeA2uiFormPayloadDebris(trimmed)]
    for (const chunk of Array.from(new Set(candidates))) {
      try {
        const r = A2uiRender.parseFormPayload(chunk)
        if (r) return r
      } catch {
        /* try next */
      }
    }
    return null
  }

  /** 流式标记 incomplete 时，若 lenient 已能解析出 formId，仍允许展开 */
  static isLenientFormPayloadExpandable(container: HTMLElement): boolean {
    const payloadAttr = container.getAttribute("data-a2ui-form-payload")
    if (!payloadAttr) return false
    return A2uiRender.tryParseFormPayloadLenient(A2uiRender.unescapeHtml(payloadAttr)) != null
  }

  /**
   * 解析 a2ui-form payload 文本
   *
   * 接受三种语法：
   * - 纯文本 formId（不含 `{`）：`会诊开始确认`
   * - JSON 对象：`{ "formId": "x", "data": {...} }`
   * - 单字段 JSON 字符串：`"x"`（直接当 formId）
   */
  static parseFormPayload(text: string): { formId: string; data?: Record<string, unknown> } | null {
    const trimmed = text.trim()
    if (!trimmed) return null

    if (trimmed.startsWith("{")) {
      const obj = JSON.parse(A2uiRender.stripJsonComments(trimmed))
      if (typeof obj?.formId !== "string" || !obj.formId.trim()) {
        throw new Error("missing 'formId' string")
      }
      const data = obj.data && typeof obj.data === "object" ? (obj.data as Record<string, unknown>) : undefined
      return { formId: obj.formId.trim(), data }
    }
    if (trimmed.startsWith('"')) {
      const quoted = JSON.parse(trimmed)
      if (typeof quoted !== "string") throw new Error("expected string formId")
      return { formId: quoted.trim() }
    }
    return { formId: trimmed }
  }

  /**
   * 调用后端 `GET /a2ui-template/:formId` 拉取模板。
   * 实际请求 URL 经 {@link buildA2uiBackendUrl} 生成，会附加 {@link A2uiHttpConfig} 的 prefix（如 `/agentrt`）与 directory。
   */
  static async fetchFormTemplate(
    formId: string,
    options: { agent?: string; bundleId?: string } = {},
  ): Promise<{ formId: string; bundleId: string | null; content: any } | null> {
    const extra: Record<string, string> = {}
    const resolvedAgent = options.agent?.trim() || A2uiHttpConfig.getAgent?.()?.trim()
    if (resolvedAgent) extra.agent = resolvedAgent
    if (options.bundleId) extra.bundleId = options.bundleId
    const url = buildA2uiBackendUrl(
      `/a2ui-template/${encodeURIComponent(formId)}`,
      Object.keys(extra).length > 0 ? extra : undefined,
    )
    const resp = await a2uiFetch(url, { method: "GET" })
    if (!resp.ok) {
      const text = await resp.text().catch(() => "")
      throw new Error(`HTTP ${resp.status} ${resp.statusText}${text ? `: ${text}` : ""}`)
    }
    return (await resp.json()) as { formId: string; bundleId: string | null; content: any }
  }

  /**
   * 合并模板内容与 LLM 提供的 data 覆盖
   *
   * 模板可能是「简化组件格式」（{ components, data }）或「标准消息格式」。
   * 简化格式时：浅合并 data 字段（override 覆盖 template）。
   * 标准格式时：暂不合并（A2UI 引擎会自行处理 createSurface.data + updateDataModel）。
   */
  static mergeFormData(content: any, override?: Record<string, unknown>): any {
    if (!override || Object.keys(override).length === 0) return content
    if (content && Array.isArray(content.components)) {
      const merged = { ...(content.data ?? {}), ...override }
      return { ...content, data: merged }
    }
    return content
  }

  /**
   * 提交 question surface 的答案到后端
   *
   * 调用 HTTP POST /interact/:requestID/reply，将用户选择回传给 Agent。
   * 需要通过 SSE 收到的 SurfaceRequest 中的 requestID 来定位。
   * 这里用 surfaceId 查找 store 中匹配的 request。
   */
  private static async postSurfaceReply(
    surfaceId: string,
    context: Record<string, unknown>,
  ): Promise<void> {
    // 将 context 中的答案转为 Record<string, string[]> 格式
    const answers: Record<string, string[]> = {}
    for (const [key, value] of Object.entries(context)) {
      if (Array.isArray(value)) {
        answers[key] = value.map(String)
      } else if (value !== undefined && value !== null) {
        answers[key] = [String(value)]
      }
    }
    await A2uiRender.postSurfaceAnswers(surfaceId, answers, [])
  }

  /**
   * 直接提交结构化 answers 到后端 surface reply 接口
   *
   * 与 postSurfaceReply 的区别：调用方已经把 answers 组装为后端要求的
   * `Record<string, string[]>`，本方法仅负责定位 requestID + HTTP POST，
   * 用于模板 action 回调等需要自定义 answers 形态的场景。
   */
  static async postSurfaceAnswers(
    surfaceId: string,
    answers: Record<string, string[]>,
    fallbackSurfaceIds: string[] = [],
  ): Promise<void> {
    const requestID = A2uiRender.findSurfaceRequestID(surfaceId, ...fallbackSurfaceIds)
    if (!requestID) {
      console.warn(
        `[A2UI] No pending surface request found for surfaceId=${surfaceId}` +
          (fallbackSurfaceIds.length ? ` (fallbacks tried: ${fallbackSurfaceIds.join(", ")})` : ""),
      )
      return
    }
    const url = buildA2uiBackendUrl(`/interact/${requestID}/reply`)
    const resp = await a2uiFetch(url, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ data: answers }),
    })
    if (!resp.ok) {
      throw new Error(`Surface reply failed: ${resp.status} ${resp.statusText}`)
    }
  }

  /**
   * 拒绝 question surface
   *
   * 调用 HTTP POST /interact/:requestID/reject，通知 Agent 用户忽略了问题。
   */
  private static async postSurfaceReject(surfaceId: string): Promise<void> {
    const requestID = A2uiRender.findSurfaceRequestID(surfaceId)
    if (!requestID) {
      console.warn(`[A2UI] No pending surface request found for surfaceId=${surfaceId}`)
      return
    }
    const url = buildA2uiBackendUrl(`/interact/${requestID}/reject`)
    const resp = await a2uiFetch(url, {
      method: "POST",
    })
    if (!resp.ok) {
      throw new Error(`Surface reject failed: ${resp.status} ${resp.statusText}`)
    }
  }

  /**
   * 禁用已回答的 question surface 的交互组件
   *
   * 通过 updateComponents 消息将 WiRadioGroup/WiCheckboxGroup/WButton 设为 disabled，
   * 确保用户提交后不再可交互。
   */
  private static disableQuestionSurface(processor: any, surfaceId: string): void {
    try {
      processor.processMessages([
        {
          version: "v0.9",
          updateComponents: {
            surfaceId,
            components: [
              { id: "submit", component: "WButton", properties: { disabled: true } },
              { id: "dismiss", component: "WButton", properties: { disabled: true } },
            ],
          },
        },
      ])
    } catch {
      // 禁用失败不影响主流程
    }
  }

  /**
   * 查找 store 中匹配 surfaceId 的 SurfaceRequest 的 requestID
   *
   * Surface store 由 SSE / 会话同步通过 `publishA2uiSurfaceStore` 写入 window。
   * 此方法按候选顺序遍历：先匹配模板 JSON 的 surfaceId，再匹配后备 id（如 formId）。
   * 当后端 await_surface 仍用文件名/formId 广播 SurfaceRequest 时，可用 data-a2ui-form-id 命中。
   */
  private static findSurfaceRequestID(...candidates: (string | null | undefined)[]): string | null {
    const store = getA2uiSurfaceStore()
    if (!store) return null
    const ordered: string[] = []
    for (const c of candidates) {
      if (typeof c !== "string") continue
      const t = c.trim()
      if (!t || ordered.includes(t)) continue
      ordered.push(t)
    }
    for (const surfaceId of ordered) {
      for (const requests of Object.values<any[]>(store)) {
        for (let i = requests.length - 1; i >= 0; i--) {
          if (requests[i].surfaceId === surfaceId) return requests[i].id
        }
      }
    }
    return null
  }

  /**
   * 从 MessageProcessor 的 surfaces 中选出与 setup 内 syncSurface 一致的「主」surfaceId。
   * 优先有组件或 componentTree 的 surface；否则取 a2uiId（若存在）；再否则第一个。
   */
  static pickPrimarySurfaceId(processor: { getSurfaces: () => ReadonlyMap<string, any> }, a2uiId: string): string | null {
    const surfaces = processor.getSurfaces()
    let selectedSurfaceId: string | null = null

    for (const [key, s] of surfaces) {
      const componentCount =
        s.components instanceof Map ? s.components.size : typeof s.components === "object" ? Object.keys(s.components).length : 0
      if (componentCount > 0 || s.componentTree) {
        selectedSurfaceId = key
        break
      }
    }

    if (!selectedSurfaceId) {
      if (surfaces.has(a2uiId)) {
        selectedSurfaceId = a2uiId
      } else {
        const firstEntry = Array.from(surfaces.entries())[0]
        if (firstEntry) selectedSurfaceId = firstEntry[0]
      }
    }

    return selectedSurfaceId
  }

  /**
   * 从模板 JSON 中提取 loadEventHandler.inputParams
   *
   * 模板结构示例：
   * { "loadEventHandler": { "api": "/some/api/url", "inputParam": [...] } }
   *
   * 每条须含非空 name；desc、dataType 可选（缺省 desc 为 ""、dataType 为 string）。
   * 不再解析 source：模板里写什么都忽略，输出一律 `source: "reasoning"`，由 `buildBusinessParamsViaReasoning` 调推理接口。
   *
   * @returns 规范化后的 inputParams 数组，或 null（模板不含此字段时）
   */
  static extractInputParams(templateContent: any): A2uiInputParam[] | null {
    if (!templateContent || typeof templateContent !== "object") return null
    const loadEventHandler = templateContent.loadEventHandler
    if (!loadEventHandler || typeof loadEventHandler !== "object") return null
    const inputParams = loadEventHandler.inputParams
    if (!Array.isArray(inputParams)) return null
    const out: A2uiInputParam[] = []
    for (const p of inputParams) {
      if (!p || typeof p !== "object") continue
      const name = typeof p.name === "string" ? p.name.trim() : ""
      if (!name) continue
      const desc = typeof p.desc === "string" ? p.desc.trim() : ""
      const dt = p.dataType
      const dataType: "string" | "number" | "boolean" =
        dt === "number" || dt === "boolean" ? dt : "string"
      out.push({ source: "reasoning", name, dataType, desc })
    }
    return out
  }

  /**
   * 从模板 JSON 中提取 loadEventHandler.url
   *
   * 模板结构示例：
   * { "loadEventHandler": { "url": "/apimdt/api/mdt/biz/consultation/arrangement/query" } }
   *
   * @returns url 字符串，或 null（模板不含此字段时）
   */
  static extractLoadEventUrl(templateContent: any): string | null {
    if (!templateContent || typeof templateContent !== "object") return null
    const loadEventHandler = templateContent.loadEventHandler
    if (!loadEventHandler || typeof loadEventHandler !== "object") return null
    const url = loadEventHandler.url
    return typeof url === "string" && url.trim() ? url.trim() : null
  }

  /**
   * 通过 loadEventHandler.url 加载初始数据
   *
   * 用 sessionCtx 的值作为 RequestBody 发起 POST 请求（IHSMDT backend 接口要求 POST + JSON body），
   * 返回后端 { code, data } 结构。
   *
   * @returns 成功时返回 { code, data }，失败时返回 null
   */
  static async fetchLoadEventData(
    url: string,
    sessionCtx: Record<string, unknown>,
  ): Promise<{ code: number; data: Record<string, unknown> } | null> {
    try {
      const resp = await a2uiFetch(url, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ sessionCtx }),
      })
      const json = await resp.json()
      return json
    } catch (err) {
      console.warn("[A2uiRender] loadEventHandler fetch failed", { url, error: (err as Error).message })
      return null
    }
  }

  /**
   * 从模板 JSON 中提取 a2uiParams（渲染后推理并 updateDataModel）。
   *
   * 读取两个来源：
   * 1. 根层 templateContent.a2uiParams（tar 格式，含 itemFields）
   * 2. loadEventHandler.a2uiParams（name 格式，兼容旧模板）
   *
   * tar / desc 必填；dateType typo 归一为 dataType。
   * 不支持 source: sessionStorage，该类条目跳过。
   */
  static extractA2uiParams(templateContent: any): A2uiParamEntry[] | null {
    if (!templateContent || typeof templateContent !== "object") return null
    const out: A2uiParamEntry[] = []

    // 源 1: 根层 a2uiParams（tar 格式）
    const rootParams = templateContent.a2uiParams
    if (Array.isArray(rootParams)) {
      for (const p of rootParams) {
        if (!p || typeof p !== "object") continue
        const tar = typeof p.tar === "string" ? p.tar.trim() : ""
        const desc = typeof p.desc === "string" ? p.desc.trim() : ""
        if (!tar || !desc) continue
        const dt = p.dataType ?? p.dateType
        const dataType: "string" | "number" | "boolean" | "array" | "object" | undefined =
          dt === "number" || dt === "boolean" || dt === "array" || dt === "object" ? dt : undefined
        const itemFields: A2uiParamItemField[] = []
        if (Array.isArray(p.itemFields)) {
          for (const f of p.itemFields) {
            if (!f || typeof f !== "object") continue
            const fTar = typeof f.tar === "string" ? f.tar.trim() : ""
            const fDesc = typeof f.desc === "string" ? f.desc.trim() : ""
            if (!fTar || !fDesc) continue
            const fDt = f.dataType ?? f.dateType
            const fDataType: "string" | "number" | "boolean" | "array" | "object" | undefined =
              fDt === "number" || fDt === "boolean" || fDt === "array" || fDt === "object" ? fDt : undefined
            itemFields.push({ tar: fTar, desc: fDesc, dataType: fDataType })
          }
        }
        out.push({ tar, dataType, dateType: typeof p.dateType === "string" ? p.dateType : undefined, desc, itemFields: itemFields.length > 0 ? itemFields : undefined })
      }
    }

    // 源 2: loadEventHandler.a2uiParams（name 格式，兼容旧模板）
    const loadEventHandler = templateContent.loadEventHandler
    if (loadEventHandler && typeof loadEventHandler === "object") {
      const legacyParams = loadEventHandler.a2uiParams
      if (Array.isArray(legacyParams)) {
        for (const p of legacyParams) {
          if (!p || typeof p !== "object") continue
          const name = typeof p.name === "string" ? p.name.trim() : ""
          const desc = typeof p.desc === "string" ? p.desc.trim() : ""
          if (!name || !desc) continue
          if ("source" in p) {
            if (p.source === "sessionStorage") continue
            if (p.source !== "reasoning") continue
          }
          const dt = p.dataType ?? p.dateType
          const dataType: "string" | "number" | "boolean" | "array" | "object" | undefined =
            dt === "number" || dt === "boolean" || dt === "array" || dt === "object" ? dt : undefined
          // name → tar: 加 "/" 前缀作为数据模型路径
          out.push({ tar: "/" + name, dataType, desc })
        }
      }
    }

    return out.length > 0 ? out : null
  }

  /**
   * 从模板根字段 sessionCtxParams 提取名称列表，供 processMessages2 第一参 sessionCtx 使用。
   *
   * 元素可为 `{ name: string }` 或字符串（视为 name）。
   *
   * @returns 规范化后的条目数组，或 null（模板不含有效字段时）
   */
  static extractSessionCtxParams(templateContent: any): Array<{ name: string }> | null {
    if (!templateContent || typeof templateContent !== "object") return null
    const raw = templateContent.sessionCtxParams
    if (!Array.isArray(raw) || raw.length === 0) return null
    const out: Array<{ name: string }> = []
    for (const item of raw) {
      if (typeof item === "string" && item.trim()) {
        out.push({ name: item.trim() })
      } else if (item && typeof item === "object" && typeof item.name === "string" && item.name.trim()) {
        out.push({ name: item.name.trim() })
      }
    }
    return out.length > 0 ? out : null
  }

  /**
   * 从模板根字段 sessionCtxOutParams 提取名称列表，供 action 成功后将 data 中的值回写 sessionStorage。
   *
   * 元素可为 `{ name: string }` 或字符串（视为 name）。`type`/`desc` 仅作文档，不参与逻辑。
   *
   * @returns 规范化后的条目数组，或 null（模板不含有效字段时）
   */
  static extractSessionCtxOutParams(templateContent: any): Array<{ name: string }> | null {
    if (!templateContent || typeof templateContent !== "object") return null
    const raw = templateContent.sessionCtxOutParams
    if (!Array.isArray(raw) || raw.length === 0) return null
    const out: Array<{ name: string }> = []
    for (const item of raw) {
      if (typeof item === "string" && item.trim()) {
        out.push({ name: item.trim() })
      } else if (item && typeof item === "object" && typeof item.name === "string" && item.name.trim()) {
        out.push({ name: item.name.trim() })
      }
    }
    return out.length > 0 ? out : null
  }

  /**
   * 在任意嵌套对象/数组中按属性名查找值：先在本对象自有属性上匹配 name，再深度优先进入子值。
   * 同层多个同名键时取 Object.keys 顺序下第一个；遇环引用则跳过已访问对象。
   *
   * @returns 未找到时 undefined（调用方勿据此覆盖 sessionStorage 已有键）
   */
  static findFirstValueByKeyDeep(root: unknown, name: string): unknown | undefined {
    if (!name) return undefined
    const visited = new WeakSet<object>()
    const walk = (node: unknown): unknown | undefined => {
      if (node === null || node === undefined) return undefined
      if (typeof node !== "object") return undefined
      if (Array.isArray(node)) {
        for (const item of node) {
          const hit = walk(item)
          if (hit !== undefined) return hit
        }
        return undefined
      }
      if (visited.has(node)) return undefined
      visited.add(node)
      const obj = node as Record<string, unknown>
      const keys = Object.keys(obj)
      for (const k of keys) {
        if (k === name) return obj[k]
      }
      for (const k of keys) {
        const hit = walk(obj[k])
        if (hit !== undefined) return hit
      }
      return undefined
    }
    return walk(root)
  }

  /**
   * 构建 processMessages2 第一参 sessionCtx：仅按 sessionCtxParams 的 name
   * 从 sessionStorage「agentrt」JSON 对象中取值。
   */
  static buildSessionCtxFromAgentrt(sessionCtxParamEntries: Array<{ name: string }> | null): Record<string, unknown> {
    const sessionCtx: Record<string, unknown> = {}
    if (!sessionCtxParamEntries?.length) return sessionCtx
    for (const { name } of sessionCtxParamEntries) {
      try {
        sessionCtx[name] = A2uiRender.readSessionStorageParam(name)
      } catch {
        sessionCtx[name] = null
      }
    }
    return sessionCtx
  }

  /**
   * 构建 processMessages2 第二参 businessParams：对 loadEventHandler.inputParams
   * 全体条目调用 POST /a2ui-template/reasoning（请求前将 source 统一为 reasoning）。
   */
  static async buildBusinessParamsViaReasoning(
    inputParams: A2uiInputParam[],
    formId: string,
  ): Promise<Record<string, unknown>> {
    const coerced: A2uiInputParam[] = inputParams.map((p) => ({ ...p, source: "reasoning" }))
    const out: Record<string, unknown> = {}
    try {
      const reasoningResult = await A2uiRender.fetchReasoningParams(coerced, formId)
      for (const p of inputParams) {
        const v = reasoningResult.values[p.name]
        out[p.name] = v !== undefined ? v : null
      }
      for (const err of reasoningResult.errors) {
        out[err.name] = null
      }
    } catch {
      for (const p of inputParams) {
        out[p.name] = null
      }
    }
    return out
  }

  /**
   * 从 agent 传入的 data 参数提取 a2uiParams 推理值，写入 processor data model。
   *
   * 由于 processor 的 setDataByPath 只能写入 Map 和 Array，无法写入普通 JS 对象属性，
   * 数组参数（Case B）采用「整体数组合并」策略：
   *   1. 从 processor 读取 loadEventHandler 已加载的数组（如 /teams）
   *   2. 将 agentData 中的推理子字段（time、timeText）合并进已有数组项
   *   3. 写回整个合并后的数组到 tar 路径
   * 这样 a2uiParams 值优先级高于 loadEventHandler（后写入覆盖同路径值）。
   */
  static applyA2uiParamsFromAgentData(
    processor: any,
    surfaceId: string,
    a2uiParams: A2uiParamEntry[],
    agentData: Record<string, unknown>,
  ): void {
    if (!a2uiParams.length || typeof processor.processMessages !== "function") return

    for (const p of a2uiParams) {
      const dataKey = p.tar.replace(/^\//, "")
      const value = agentData[dataKey]
      if (value === undefined) continue

      if (p.itemFields && p.itemFields.length > 0 && p.dataType === "array") {
        // Case B: 数组参数 — 整体合并策略
        if (!Array.isArray(value)) continue

        // 读取 loadEventHandler 已写入的数组数据
        let existingArray: any[] | null = null
        try {
          const existing = processor.getDataValue?.(surfaceId, p.tar)
          if (Array.isArray(existing)) {
            existingArray = existing
          }
        } catch {
          // 读取失败不影响流程
        }

        if (existingArray && existingArray.length > 0) {
          // 合并：将 agentData 推理值写入对应索引的已有数组项
          const mergedArray = existingArray.map((item: any, i: number) => {
            const agentItem = value[i]
            if (!agentItem || typeof agentItem !== "object") return item
            const merged = { ...item }
            for (const field of p.itemFields!) {
              const subFieldName = field.tar.replace(/^@row\./, "")
              const subValue = agentItem[subFieldName]
              if (subValue !== undefined) {
                merged[subFieldName] = subValue
              }
            }
            return merged
          })
          // 写回整个合并后的数组（覆盖 loadEventHandler 的原始数组）
          processor.processMessages([
            { version: "v0.9", updateDataModel: { surfaceId, path: p.tar, value: mergedArray } },
          ])
        } else {
          // loadEventHandler 数据尚未加载，直接写 agentData 数组
          processor.processMessages([
            { version: "v0.9", updateDataModel: { surfaceId, path: p.tar, value } },
          ])
        }
      } else {
        // Case A: 简单参数 — 直接写入 tar 路径
        processor.processMessages([
          { version: "v0.9", updateDataModel: { surfaceId, path: p.tar, value } },
        ])
      }
    }
  }

  /**
   * 对 a2uiParams 条目调用推理接口，再按各 name 作为 path 写入 processor data model。
   */
  static async applyA2uiParamsToDataModel(
    processor: any,
    surfaceId: string,
    params: A2uiInputParam[],
    formId: string,
  ): Promise<void> {
    if (!params.length || typeof processor.processMessages !== "function") return
    const business = await A2uiRender.buildBusinessParamsViaReasoning(params, formId)
    for (const p of params) {
      const value = business[p.name]
      processor.processMessages([
        {
          version: "v0.9",
          updateDataModel: { surfaceId, path: p.name, value },
        },
      ])
    }
  }

  /**
   * 从 sessionStorage 的 "agentrt" 键中读取指定参数值
   *
   * 数据结构：sessionStorage.getItem("agentrt") 返回一个 JSON 字符串，
   * 解析后为 { [name]: value } 对象。按 param.name 取子属性。
   * 缺失 "agentrt" 键、JSON 解析失败或属性不存在时返回 null。
   */
  static readSessionStorageParam(name: string): unknown {
    try {
      const ss = typeof window !== "undefined" && window.sessionStorage
        ? window.sessionStorage
        : (typeof globalThis !== "undefined" && globalThis.sessionStorage
          ? globalThis.sessionStorage
          : null)
      if (!ss) return null
      const raw = ss.getItem("agentrt")
      if (!raw) return null
      const obj = JSON.parse(raw)
      if (obj && typeof obj === "object" && name in obj) {
        return obj[name]
      }
      return null
    } catch {
      return null
    }
  }

  /**
   * 将 patch 合并进 sessionStorage「agentrt」JSON 对象（浅合并顶层键）。
   * patch 为空或 sessionStorage 不可用时 no-op；写入失败静默忽略。
   */
  static mergeAgentrtSessionStoragePatch(patch: Record<string, unknown>): void {
    if (!patch || Object.keys(patch).length === 0) return
    try {
      const ss =
        typeof window !== "undefined" && window.sessionStorage
          ? window.sessionStorage
          : typeof globalThis !== "undefined" && globalThis.sessionStorage
            ? globalThis.sessionStorage
            : null
      if (!ss) return
      let agentrt: Record<string, unknown> = {}
      const raw = ss.getItem("agentrt")
      if (raw) {
        const parsed: unknown = JSON.parse(raw)
        if (parsed && typeof parsed === "object" && !Array.isArray(parsed)) {
          agentrt = { ...(parsed as Record<string, unknown>) }
        }
      }
      Object.assign(agentrt, patch)
      ss.setItem("agentrt", JSON.stringify(agentrt))
    } catch {
      /* sessionStorage 写入失败不影响主流程 */
    }
  }

  /**
   * 调用后端推理接口，对 inputParams 做 LLM 推理（调用方应保证条目符合后端 schema）。
   *
   * POST（经 {@link buildA2uiBackendUrl}）`/a2ui-template/reasoning`，可带 {@link A2uiHttpConfig} 的 prefix 与 directory。
   * 输入：{ formId, inputParams, sessionID?, sessionContext? }
   * 输出：{ values: { [name]: value }, errors: [{ name, message }] }
   */
  private static async fetchReasoningParams(
    inputParams: A2uiInputParam[],
    formId: string,
  ): Promise<{ values: Record<string, unknown>; errors: Array<{ name: string; message: string }> }> {
    const resp = await a2uiFetch(buildA2uiBackendUrl("/a2ui-template/reasoning"), {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        formId,
        inputParams,
        sessionID: "",
        sessionContext: "",
      }),
    })
    if (!resp.ok) {
      throw new Error(`Reasoning API failed: HTTP ${resp.status} ${resp.statusText}`)
    }
    return (await resp.json()) as { values: Record<string, unknown>; errors: Array<{ name: string; message: string }> }
  }

  /**
   * 解析模板 action 回调使用的 A2UI surfaceId（与 SurfaceRequest.surfaceId、updateDataModel 一致）。
   * 优先 actionInfo.surfaceId，其次容器 data-a2ui-surface-id（模板模式持久化的模板 surfaceId），
   * 再退回 data-a2ui-id（位置索引兜底）；不使用 data-a2ui-form-id（表单业务 id 与 surface id 可能不同）。
   */
  static resolveActionCallbackSurfaceId(actionInfo: Record<string, any>, container: HTMLElement): string {
    const fromAction = actionInfo?.surfaceId
    if (typeof fromAction === "string" && fromAction.trim()) return fromAction.trim()
    const fromTemplateAttr = container.getAttribute("data-a2ui-surface-id")
    if (typeof fromTemplateAttr === "string" && fromTemplateAttr.trim()) return fromTemplateAttr.trim()
    const fromDom = container.getAttribute("data-a2ui-id")
    if (typeof fromDom === "string" && fromDom.trim()) return fromDom.trim()
    return ""
  }

  /**
   * 创建模板 action 回调，供 processMessages2 使用
   *
   * 回调签名：(actionInfo: Record<string, any>, interfaceInfo: Record<string, any>) => void
   *
   * actionInfo 关键字段：
   * - actionType："load" 时表示 loadEventHandler 初始数据加载完成回调；**不走**下方 dataModel 同步、
   *   postSurfaceAnswers、clearSurfaces、showActionFeedback 等非 load 路径；预留后续单独处理。
   * - actionDesc：动作描述，回传给 agent 用，作为「执行了什么」的语义说明
   * - actionName：动作名称，仅前端可视化（toast 备选展示），不入回包
   *
   * interfaceInfo 业务接口响应约定：
   * - code 为 20000 或字符串 "20000"：成功；data 字段为业务负载，作为顶层 path/value 写入 dataModel，
   *   并以 JSON 字符串形式塞进 SurfaceReply.answers["__data"] 透传给 agent
   * - code !== 20000：失败；不写 dataModel，answers 仅携带 __success=false / __code / __message
   *
   * 写入 SurfaceReply.answers 的特殊 key 列表：
   * - __actionDesc：actionInfo.actionDesc（trimmed）
   * - __success：成功为 "true"，失败为 "false"
   * - __code：interfaceInfo.code 字符串化（存在时）
   * - __data：成功时 JSON.stringify(interfaceInfo.data ?? {})
   * - __message：失败时 String(interfaceInfo.message)（存在时）
   * - {@link A2UI_ACTION_AGENT_RELY_ANSWER_KEY}：存在 interfaceInfo.agentRely 时写入（字符串 trim，否则 JSON.stringify）；成功/失败均可携带。
   *   仅本回调链路写入，供 Surface 卡片展示 rely，勿与其它 Surface 回包来源混用。
   *
   * 后端协议 SurfaceReply.answers: Record<string, string[]> 不变。
   *
   * 模板根 sessionCtxOutParams：成功且存在 `__a2ui_raw_template` 时，对 data 做按名深度查找，
   * 将找到的值合并写入 sessionStorage「agentrt」（未找到的 name 不写，避免清空已有会话字段）。
   */
  static createActionCallback(
    container: HTMLElement,
    processor: any,
  ): A2uiActionCallback {
    return (actionInfo: Record<string, any>, interfaceInfo: Record<string, any>) => {
      if (actionInfo?.actionType === "load") {
        const code = (interfaceInfo as any)?.code
        const isSuccess = code === 20000 || code === "20000"
        const data = isSuccess ? ((interfaceInfo as any)?.data ?? {}) : null
        const surfaceId = A2uiRender.resolveActionCallbackSurfaceId(actionInfo, container)

        if (isSuccess && data && typeof data === "object" && !Array.isArray(data) && surfaceId) {
          // 将 API 返回数据写入 data model
          try {
            if (processor.processMessages) {
              for (const [path, value] of Object.entries(data as Record<string, unknown>)) {
                processor.processMessages([{ version: "v0.9", updateDataModel: { surfaceId, path, value } }])
              }
            }
          } catch {
            // 更新失败不影响主流程
          }
        }
        // load 事件不走 surface reply / clearSurfaces 路径
        return
      }

      const code = (interfaceInfo as any)?.code
      const isSuccess = code === 20000 || code === "20000"
      const data = isSuccess ? ((interfaceInfo as any)?.data ?? {}) : null
      const surfaceId = A2uiRender.resolveActionCallbackSurfaceId(actionInfo, container)

      if (isSuccess && data && typeof data === "object" && !Array.isArray(data) && surfaceId) {
        const outEntries = A2uiRender.extractSessionCtxOutParams((container as any).__a2ui_raw_template)
        if (outEntries?.length) {
          const patch: Record<string, unknown> = {}
          for (const { name } of outEntries) {
            const v = A2uiRender.findFirstValueByKeyDeep(data, name)
            if (v !== undefined) {
              patch[name] = v
            }
          }
          if (Object.keys(patch).length > 0) {
            A2uiRender.mergeAgentrtSessionStoragePatch(patch)
          }
        }
        // 成功：把 data 顶层字段写入 processor dataModel（保持与现有 onEvent 语义兼容）
        try {
          if (processor.processMessages) {
            for (const [path, value] of Object.entries(data as Record<string, unknown>)) {
              processor.processMessages([
                {
                  version: "v0.9",
                  updateDataModel: { surfaceId, path, value },
                },
              ])
            }
          }
        } catch {
          // 更新失败不影响主流程
        }
      }

      if (surfaceId) {
        const answers = A2uiRender.buildActionReplyAnswers(actionInfo, interfaceInfo, isSuccess)
        const formIdAttr = container.getAttribute("data-a2ui-form-id")
        const formFallback =
          typeof formIdAttr === "string" && formIdAttr.trim() ? [formIdAttr.trim()] : []
        A2uiRender.postSurfaceAnswers(surfaceId, answers, formFallback)
          .then(() => {
            if (isSuccess && typeof processor?.clearSurfaces === "function") {
              try {
                processor.clearSurfaces(surfaceId)
              } catch (err) {
                console.warn(
                  `[A2UI] clearSurfaces failed for surfaceId=${surfaceId}: ${(err as Error).message}`,
                )
              }
            }
          })
          .catch((err) => {
            console.warn(`[A2UI] template action surface reply failed: ${(err as Error).message}`)
          })
      }

      A2uiRender.showActionFeedback(actionInfo, isSuccess)
    }
  }

  /**
   * 把 actionInfo + interfaceInfo 整理成后端协议要求的 answers 形态
   *
   * 见 createActionCallback JSDoc 中的特殊 key 约定。
   * 当前仓库内仅应由 createActionCallback 调用，以保证 agentRely → {@link A2UI_ACTION_AGENT_RELY_ANSWER_KEY} 语义单一。
   */
  static buildActionReplyAnswers(
    actionInfo: Record<string, any>,
    interfaceInfo: Record<string, any>,
    isSuccess: boolean,
  ): Record<string, string[]> {
    const answers: Record<string, string[]> = {}
    const desc = actionInfo?.actionDesc
    if (typeof desc === "string" && desc.trim()) answers["__actionDesc"] = [desc.trim()]
    answers["__success"] = [isSuccess ? "true" : "false"]
    const code = (interfaceInfo as any)?.code
    if (code !== undefined) answers["__code"] = [String(code)]
    if (isSuccess) {
      const data = (interfaceInfo as any)?.data
      answers["__data"] = [JSON.stringify(data ?? {})]
    } else {
      const msg = (interfaceInfo as any)?.message
      if (msg !== undefined) answers["__message"] = [String(msg)]
    }
    const rely = (interfaceInfo as any)?.agentRely
    if (rely !== undefined && rely !== null) {
      const encoded =
        typeof rely === "string" ? rely.trim() : JSON.stringify(rely)
      if (encoded) answers[A2UI_ACTION_AGENT_RELY_ANSWER_KEY] = [encoded]
    }
    return answers
  }

  /**
   * 显示模板动作操作的反馈提示
   *
   * 成功/失败由调用方根据 interfaceInfo.code === 20000 判定后传入。
   */
  private static showActionFeedback(actionInfo: Record<string, any>, isSuccess: boolean): void {
    const desc = actionInfo.actionDesc ?? actionInfo.actionName ?? "unknown"
    const message = isSuccess
      ? `操作「${desc}」执行成功`
      : `操作「${desc}」执行失败`

    // 尝试使用全局 toast 系统；如果不可用则 console.log
    const toastStore = (window as any).__a2ui_toast_store
    if (toastStore && typeof toastStore.add === "function") {
      toastStore.add({
        type: isSuccess ? "success" : "error",
        message,
        duration: 3000,
      })
    } else {
      if (isSuccess) {
        console.info(`[A2UI] ${message}`)
      } else {
        console.warn(`[A2UI] ${message}`)
      }
    }
  }
}