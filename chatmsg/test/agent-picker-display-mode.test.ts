import { describe, expect, it } from "vitest"
import { resolveAgentPickerTriggerLabel } from "../src/prompt/agentPickerDisplayMode"

describe("resolveAgentPickerTriggerLabel", () => {
  it("shows agent name in single-agent mode even when group exists", () => {
    expect(
      resolveAgentPickerTriggerLabel({
        displayMode: "agent",
        groupDisplayName: "临床协作",
        agentDisplayName: "MDT秘书",
      }),
    ).toBe("MDT秘书")
  })

  it("shows group name when user explicitly picked a group", () => {
    expect(
      resolveAgentPickerTriggerLabel({
        displayMode: "group",
        groupDisplayName: "临床协作",
        agentDisplayName: "MDT秘书",
      }),
    ).toBe("临床协作")
  })

  it("falls back to agent name when group label missing", () => {
    expect(
      resolveAgentPickerTriggerLabel({
        displayMode: "group",
        agentDisplayName: "MDT秘书",
      }),
    ).toBe("MDT秘书")
  })
})
