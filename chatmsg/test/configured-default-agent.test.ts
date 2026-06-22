import { describe, expect, it } from "vitest"
import { configuredDefaultAgentFromConfig } from "../src/session/AgentrtHttp"

describe("configuredDefaultAgentFromConfig", () => {
  it("reads flat config body", () => {
    expect(configuredDefaultAgentFromConfig({ defaultAgent: "build" })).toBe("build")
  })

  it("reads Result-wrapped config body", () => {
    expect(
      configuredDefaultAgentFromConfig({ code: 200, data: { defaultAgent: "npcx" } }),
    ).toBe("npcx")
  })

  it("returns undefined when missing", () => {
    expect(configuredDefaultAgentFromConfig({})).toBeUndefined()
    expect(configuredDefaultAgentFromConfig(null)).toBeUndefined()
  })
})
