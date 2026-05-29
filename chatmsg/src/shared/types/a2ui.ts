/** A2UI markdown 扩展类型定义 */

export interface MarkedExtension {
  extensions: Array<{
    name: string
    level: string
    start: (src: string) => number | undefined
    tokenizer: (src: string) => any
    renderer: (token: any) => string
  }>
}

/** A2UI JSON 消息顶层结构（与 mdt-agt/a2ui 模板格式一致） */
export interface A2uiPayload {
  components: A2uiComponent[]
  data?: Record<string, any>
}

/** A2UI 单个组件描述 */
export interface A2uiComponent {
  id: string
  component: string
  children?: string[]
  [key: string]: any
}

/** A2UI 渲染实例（每个 markdown 根容器一个） */
export interface A2uiInstance {
  app: any | null
  containers: Map<string, { mounted: boolean; payload: A2uiPayload | null }>
}

/**
 * 模板 inputParam 条目（来自 loadEventHandler.inputParams）。
 * `extractInputParams` 会忽略模板中的 source，统一规范为 reasoning 再参与 `buildBusinessParamsViaReasoning`。
 */
export interface A2uiInputParam {
  source: "sessionStorage" | "reasoning"
  name: string
  dataType: "string" | "number" | "boolean"
  desc: string
}

/**
 * 模板 loadEventHandler.a2uiParams 单条（渲染后仅通过推理取值，再按 name 作为 path 写 data model）。
 * name / desc 必填；dataType 可选。不支持 sessionStorage，条目一律按 reasoning 调用后端。
 */
export interface A2uiTemplateParam {
  name: string
  desc: string
  dataType?: "string" | "number" | "boolean"
}

/** a2uiParams itemFields 子条目 —— 数组参数每项中需要推理的字段 */
export interface A2uiParamItemField {
  tar: string          // 行级路径 "@row.time"
  desc: string
  dataType?: "string" | "number" | "boolean" | "array" | "object"
}

/**
 * 根层 a2uiParams 单条 —— 通过后端推理取值后按 tar 写入 data model。
 * tar / desc 必填；dataType 可选；数组类型可带 itemFields 指定每项需推理的子字段。
 * dateType 为模板 typo 兼容字段，提取时统一归一为 dataType。
 */
export interface A2uiParamEntry {
  tar: string
  desc: string
  dataType?: "string" | "number" | "boolean" | "array" | "object"
  dateType?: string    // 模板 typo 兼容
  itemFields?: A2uiParamItemField[]
}

/** SurfaceReply answers 键：仅 A2uiRender.createActionCallback → buildActionReplyAnswers 写入；SurfaceToolPart 依此展示 rely */
export const A2UI_ACTION_AGENT_RELY_ANSWER_KEY = "__a2uiActionAgentRely"

/**
 * processMessages2 的 actionCallback 参数类型
 *
 * 与 win-design-a2ui-vue MessageProcessor.processMessages2 的第四个参数签名一致：
 * (actionInfo: Record<string, any>, interfaceInfo: Record<string, any>) => void
 *
 * actionInfo: 动作元数据
 * - actionDesc：动作描述，作为「执行了什么」的语义说明回传给后端 agent
 * - actionName：动作名称，目前仅前端 toast 备选展示使用，不入回包
 *
 * interfaceInfo: 业务接口返回 JSON，约定 `{ code, data?, message? }`
 * - code 为 20000 或字符串 "20000" 视为成功，data 字段为业务负载（写入 dataModel + JSON 化进 answers）
 * - 否则视为失败，message 字段为错误描述（仅入 answers，不写 dataModel）
 * - agentRely（可选）：字符串或可 JSON 序列化的值；仅应由模板 action 的业务回调传入，经 createActionCallback 写入 answers[{@link A2UI_ACTION_AGENT_RELY_ANSWER_KEY}]
 *
 * 详细应答打包规则见 A2uiRender.createActionCallback 与 buildActionReplyAnswers。
 */
export type A2uiActionCallback = (actionInfo: Record<string, any>, interfaceInfo: Record<string, any>) => void