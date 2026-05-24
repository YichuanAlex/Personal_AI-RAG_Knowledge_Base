import { describe, expect, test } from "bun:test"
import { QuestionToA2ui } from "../src/a2ui-util/question/QuestionToA2ui"
import type { QuestionRequest } from "../src/a2ui-util/question/QuestionTypes"

const baseRequest = (overrides: Partial<QuestionRequest> = {}): QuestionRequest => ({
  id: "question_01",
  sessionID: "session_01",
  questions: [
    {
      question: "您希望在哪里部署？",
      header: "部署位置",
      options: [
        { label: "云端", description: "公有云" },
        { label: "本地", description: "私有服务器" },
      ],
    },
  ],
  ...overrides,
})

describe("QuestionToA2ui regression", () => {
  test("single-choice question produces WiRadioGroup + WInput by default", () => {
    const payload = QuestionToA2ui.toA2uiPayload(baseRequest())
    expect(payload.components[0].id).toBe("root_space")
    expect(payload.components[0].children).toContain("q0_block")
    expect(payload.components[0].children).toContain("submit_row")

    const choice = payload.components.find((c) => c.id === "q0_input")
    expect(choice?.component).toBe("WiRadioGroup")
    expect(choice?.modelValue).toEqual({ path: "/q0/value" })
    expect(choice?.dataSource).toBe("/q0/options")

    const customInput = payload.components.find((c) => c.id === "q0_custom")
    expect(customInput?.component).toBe("WInput")

    expect(payload.data.q0).toMatchObject({
      options: [
        { value: "云端", label: "云端" },
        { value: "本地", label: "本地" },
      ],
      value: "",
      custom: "",
    })
  })

  test("multi-choice question switches to WiCheckboxGroup with array initial value", () => {
    const payload = QuestionToA2ui.toA2uiPayload(
      baseRequest({
        questions: [
          {
            question: "选择参与科室",
            header: "科室",
            multiple: true,
            options: [
              { label: "心内科", description: "" },
              { label: "肿瘤科", description: "" },
            ],
          },
        ],
      }),
    )
    const choice = payload.components.find((c) => c.id === "q0_input")
    expect(choice?.component).toBe("WiCheckboxGroup")
    expect(payload.data.q0.value).toEqual([])
  })

  test("custom=false removes WInput", () => {
    const payload = QuestionToA2ui.toA2uiPayload(
      baseRequest({
        questions: [
          {
            question: "确认开始？",
            header: "确认",
            custom: false,
            options: [
              { label: "是", description: "" },
              { label: "否", description: "" },
            ],
          },
        ],
      }),
    )
    expect(payload.components.find((c) => c.id === "q0_custom")).toBeUndefined()
  })

  test("submit button collects path references for every question", () => {
    const payload = QuestionToA2ui.toA2uiPayload(
      baseRequest({
        questions: [
          baseRequest().questions[0],
          {
            question: "再问一题",
            header: "Q2",
            multiple: true,
            options: [{ label: "A", description: "" }],
          },
        ],
      }),
    )
    const submit = payload.components.find((c) => c.id === "submit")
    expect(submit?.action?.event?.name).toBe("submit_answer")
    const ctx = submit?.action?.event?.context as Array<{ key: string; value: { path: string } }>
    expect(ctx.find((c) => c.key === "q0_value")?.value).toEqual({ path: "/q0/value" })
    expect(ctx.find((c) => c.key === "q1_value")?.value).toEqual({ path: "/q1/value" })
    expect(ctx.find((c) => c.key === "q0_custom")).toBeDefined()
  })
})
