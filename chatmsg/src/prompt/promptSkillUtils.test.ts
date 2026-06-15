import { describe, expect, it } from "vitest"
import { applySelectedSkillToPrompt, applySelectedSkillsToPrompt, filterSkills } from "./promptSkillUtils"

describe("promptSkillUtils", () => {
  it("filterSkills matches name and description", () => {
    const items = [
      { name: "mdt-admission", description: "准入审核" },
      { name: "other", description: "demo" },
    ]
    expect(filterSkills(items, "准入")).toHaveLength(1)
    expect(filterSkills(items, "other")[0]?.name).toBe("other")
  })

  it("applySelectedSkillsToPrompt combines multiple triggers", () => {
    expect(
      applySelectedSkillsToPrompt("hello", [
        { name: "a", trigger: "/admission" },
        { name: "b", trigger: "/review" },
      ]),
    ).toBe("/admission /review hello")
  })

  it("applySelectedSkillsToPrompt combines multiple name hints", () => {
    expect(
      applySelectedSkillsToPrompt("hello", [
        { name: "mdt-admission" },
        { name: "mdt-review" },
      ]),
    ).toBe("请使用技能「mdt-admission」「mdt-review」：hello")
  })

  it("applySelectedSkillToPrompt uses trigger when present", () => {
    expect(
      applySelectedSkillToPrompt("hello", { name: "x", trigger: "/admission" }),
    ).toBe("/admission hello")
  })

  it("applySelectedSkillToPrompt falls back to skill name hint", () => {
    expect(applySelectedSkillToPrompt("hello", { name: "mdt-admission" })).toBe(
      "请使用技能「mdt-admission」：hello",
    )
  })
})
