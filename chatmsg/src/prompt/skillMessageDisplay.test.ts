import { describe, expect, it } from "vitest"
import {
  extractLeakedSkillName,
  formatSessionTitle,
  normalizeSkillMessageForDisplay,
  recoverSkillsFromLeakedText,
  splitSkillMessageTokens,
} from "./skillMessageDisplay"

describe("skillMessageDisplay", () => {
  it("extractLeakedSkillName parses chip innerText", () => {
    expect(extractLeakedSkillName("▣\n主线预测\n×\n\u200b")).toBe("主线预测")
  })

  it("recoverSkillsFromLeakedText rebuilds skill list", () => {
    expect(
      recoverSkillsFromLeakedText("▣\n主线预测\n×\n\u200b", []),
    ).toEqual({ text: "", skills: [{ name: "主线预测" }] })
  })

  it("splitSkillMessageTokens renders skill hint as chips", () => {
    expect(splitSkillMessageTokens([{ text: "请使用技能「主线龙一」" }])).toEqual([
      { text: "主线龙一", type: "skill" },
    ])
  })

  it("splitSkillMessageTokens keeps body after colon", () => {
    expect(splitSkillMessageTokens([{ text: "请使用技能「主线龙一」：分析一下" }])).toEqual([
      { text: "主线龙一", type: "skill" },
      { text: "分析一下" },
    ])
  })

  it("normalizeSkillMessageForDisplay converts leaked chip text", () => {
    expect(normalizeSkillMessageForDisplay("▣ 主线预测 × \u200b")).toBe("请使用技能「主线预测」")
    expect(normalizeSkillMessageForDisplay("▣\n主线预测\n×\n\u200b")).toBe("请使用技能「主线预测」")
  })

  it("splitSkillMessageTokens parses inline leaked chip with spaces", () => {
    expect(splitSkillMessageTokens([{ text: "▣ 主线预测 × \u200b" }])).toEqual([
      { text: "主线预测", type: "skill" },
    ])
  })

  it("formatSessionTitle strips leaked chip remove button", () => {
    expect(formatSessionTitle("▣ 主线预测 × \u200b")).toBe("主线预测")
    expect(formatSessionTitle("▣\n主线预测\n×\n\u200b")).toBe("主线预测")
  })

  it("formatSessionTitle shortens skill hint to skill name", () => {
    expect(formatSessionTitle("请使用技能「主线龙一」")).toBe("主线龙一")
  })

  it("splitSkillMessageTokens parses multiline leaked chip", () => {
    expect(splitSkillMessageTokens([{ text: "▣\n主线预测\n×\n\u200b" }])).toEqual([
      { text: "主线预测", type: "skill" },
    ])
  })
})
