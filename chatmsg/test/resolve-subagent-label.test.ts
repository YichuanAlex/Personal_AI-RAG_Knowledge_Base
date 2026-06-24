import { describe, expect, test } from "vitest"
import {
  TASK_TOOL_TITLE,
  formatSubagentParamLabel,
  resolveSubagentLabel,
} from "../src/msgpart/tools/interact/resolveSubagentLabel"

describe("resolveSubagentLabel", () => {
  test("prefers subagent_type from input", () => {
    expect(resolveSubagentLabel({ subagent_type: "build" })).toBe("build")
  })

  test("falls back to metadata.subagentType", () => {
    expect(resolveSubagentLabel({}, { subagentType: "explore" })).toBe("explore")
  })

  test("falls back to metadata.agent", () => {
    expect(resolveSubagentLabel({}, { agent: "general" })).toBe("general")
  })

  test("never shows task tool name", () => {
    expect(resolveSubagentLabel({}, { agent: "task" })).toBe("general")
  })

  test("defaults to general", () => {
    expect(resolveSubagentLabel({})).toBe("general")
  })
})

describe("formatSubagentParamLabel", () => {
  test("task title is tool name", () => {
    expect(TASK_TOOL_TITLE).toBe("task")
  })

  test("shows Build智能体 for build subagent", () => {
    expect(formatSubagentParamLabel({ subagent_type: "build" })).toBe("Build智能体")
  })

  test("shows General智能体 when unspecified", () => {
    expect(formatSubagentParamLabel({})).toBe("General智能体")
  })

  test("english uses agent suffix", () => {
    expect(formatSubagentParamLabel({ subagent_type: "build" }, null, "en")).toBe("Build agent")
  })
})
