import { describe, expect, test } from "bun:test"
import { QuestionAnswers } from "../src/a2ui-util/question/QuestionAnswers"
import type { QuestionRequest } from "../src/a2ui-util/question/QuestionTypes"

const sampleRequest: QuestionRequest = {
  id: "q_01",
  sessionID: "s_01",
  questions: [
    {
      question: "Single choice",
      header: "S",
      options: [
        { label: "A", description: "" },
        { label: "B", description: "" },
      ],
    },
    {
      question: "Multi choice",
      header: "M",
      multiple: true,
      custom: false,
      options: [
        { label: "X", description: "" },
        { label: "Y", description: "" },
      ],
    },
  ],
}

describe("QuestionAnswers regression", () => {
  test("normalizes a2ui userAction context array into record (literalString)", () => {
    const ctx = QuestionAnswers.normalizeUserActionContext([
      { key: "q0_value", value: { literalString: "A" } },
      { key: "q1_value", value: ["X", "Y"] },
    ])
    expect(ctx).toEqual({ q0_value: "A", q1_value: ["X", "Y"] })
  })

  test("normalizes already-record context unchanged", () => {
    const input = { q0_value: "A", q0_custom: "其他" }
    expect(QuestionAnswers.normalizeUserActionContext(input)).toEqual(input)
  })

  test("single-choice + custom: only selection wins when non-empty", () => {
    const out = QuestionAnswers.fromUserActionContext(sampleRequest, {
      q0_value: "A",
      q0_custom: "",
      q1_value: ["X"],
    })
    expect(out).toEqual([["A"], ["X"]])
  })

  test("custom takes over when no option selected", () => {
    const out = QuestionAnswers.fromUserActionContext(sampleRequest, {
      q0_value: "",
      q0_custom: "随便填",
      q1_value: [],
    })
    expect(out).toEqual([["随便填"], []])
  })

  test("custom appended after selection when both present", () => {
    const out = QuestionAnswers.fromUserActionContext(sampleRequest, {
      q0_value: "A",
      q0_custom: "补充",
      q1_value: ["X", "Y"],
    })
    expect(out).toEqual([["A", "补充"], ["X", "Y"]])
  })

  test("multi-choice ignores non-array value", () => {
    const out = QuestionAnswers.fromUserActionContext(sampleRequest, {
      q0_value: "A",
      q1_value: "garbage",
    })
    expect(out).toEqual([["A"], []])
  })
})
