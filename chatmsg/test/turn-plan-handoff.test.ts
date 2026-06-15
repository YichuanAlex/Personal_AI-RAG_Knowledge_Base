import { describe, expect, test } from "vitest"
import {
  isHiddenPlanHandoffUserTurn,
  isPlanHandoffSyntheticUserMessage,
} from "../src/sesturn/turnPlanHandoff"
import type { UserMessage } from "../src/shared/sdk/client"

describe("turnPlanHandoff", () => {
  test("detects plan_enter synthetic handoff text", () => {
    expect(
      isPlanHandoffSyntheticUserMessage(
        { role: "user" },
        [{ id: "p1", type: "text", text: "用户已通过 plan_enter 进入规划模式。", synthetic: true }],
      ),
    ).toBe(true)
  })

  test("todo execution synthetic is not plan handoff", () => {
    expect(
      isPlanHandoffSyntheticUserMessage(
        { role: "user" },
        [{ id: "p1", type: "text", text: "你现在只执行第 1/3 条待办。", synthetic: true }],
      ),
    ).toBe(false)
  })

  test("isHiddenPlanHandoffUserTurn hides only plan handoff turns", () => {
    const planSynthetic = { id: "u-plan", role: "user" } as UserMessage
    const todoSynthetic = { id: "u-todo", role: "user" } as UserMessage
    const getParts = (id: string) => {
      if (id === "u-plan") {
        return [{ id: "p1", type: "text", text: "用户已通过 plan_enter 进入规划模式。", synthetic: true }]
      }
      return [{ id: "p2", type: "text", text: "你现在只执行第 1/3 条待办。", synthetic: true }]
    }
    expect(isHiddenPlanHandoffUserTurn(planSynthetic, getParts)).toBe(true)
    expect(isHiddenPlanHandoffUserTurn(todoSynthetic, getParts)).toBe(false)
  })
})
