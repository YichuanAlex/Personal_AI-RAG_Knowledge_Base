import { describe, expect, it } from "vitest"
import {
  resolveAgentOptionByPickerName,
  sessionAgentDropdownLabel,
  sortSessionDropdownAgents,
} from "../src/session/sortSessionDropdownAgents"
import type { AgentOption } from "../src/sespage/SessionMainColumn.types"

function agent(name: string, extra: Partial<AgentOption> = {}): AgentOption {
  return { name, ...extra }
}

describe("sortSessionDropdownAgents", () => {
  it("orders build, plan, ask then app agents then avatars", () => {
    const input = [
      agent("mdtms", { display_name: "MDT秘书" }),
      agent("ask"),
      agent("emrwrt", { __avatar: { userId: "u1", instanceId: "1" }, display_name: "病历书写" }),
      agent("build"),
      agent("emrqc", { display_name: "病历质控" }),
      agent("plan"),
    ]
    const names = sortSessionDropdownAgents(input).map((a) => a.name)
    expect(names).toEqual(["build", "plan", "ask", "mdtms", "emrqc", "emrwrt"])
  })

  it("keeps relative order within app agents and avatars", () => {
    const input = [
      agent("a1"),
      agent("a2"),
      agent("v2", { __avatar: { userId: "u", instanceId: "2" } }),
      agent("v1", { __avatar: { userId: "u", instanceId: "1" } }),
    ]
    expect(sortSessionDropdownAgents(input).map((a) => a.name)).toEqual(["a1", "a2", "v2", "v1"])
  })
})

describe("resolveAgentOptionByPickerName", () => {
  it("matches avatar by avatarDir when picker stored directory slug", () => {
    const pool = [
      agent("1782790485960", {
        display_name: "日报分析助手",
        __avatar: { userId: "u1", instanceId: "1782790485960", avatarDir: "daily-report-analyzer" },
      }),
    ]
    const hit = resolveAgentOptionByPickerName("daily-report-analyzer", pool)
    expect(hit?.name).toBe("1782790485960")
    expect(sessionAgentDropdownLabel(hit!)).toBe("日报分析助手")
  })

  it("still matches agents by exact name", () => {
    const pool = [agent("coordinator", { display_name: "MDT智能体" })]
    expect(resolveAgentOptionByPickerName("coordinator", pool)?.display_name).toBe("MDT智能体")
  })
})

describe("sessionAgentDropdownLabel", () => {
  it("strips 数字分身 from display name", () => {
    expect(
      sessionAgentDropdownLabel(
        agent("x", { display_name: "数字分身 · 病历书写" }),
      ),
    ).toBe("病历书写")
  })
})
