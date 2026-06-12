import { describe, expect, it } from "vitest"
import {
  extractTransitionSummary,
  normalizeTransitionSingleLine,
  transitionTextHasMultipleBlocks,
  transitionTextIsExpandable,
} from "../src/sesturn/transitionTextSummary"

describe("transitionTextSummary", () => {
  it("normalizeTransitionSingleLine merges whitespace and newlines", () => {
    expect(normalizeTransitionSingleLine("  hello\nworld  ")).toBe("hello world")
  })

  it("extractTransitionSummary truncates long single sentence", () => {
    const long = "这是一段很长的过渡说明文字，用于测试在容器放不下时是否仍能正确截断摘要内容而不影响阅读体验。"
    const summary = extractTransitionSummary(long, 20)
    expect(summary.length).toBeLessThanOrEqual(21)
    expect(summary.endsWith("…")).toBe(true)
  })

  it("extractTransitionSummary skips trivial greeting-only first sentence", () => {
    const text =
      "你好！你要求调用病情摘要（资格审核单），会诊申请ID为99。让我先建立会诊上下文。\n\n首先，加载准入审核 Skill。"
    const summary = extractTransitionSummary(text)
    expect(summary).not.toBe("你好！")
    expect(summary).toContain("病情摘要")
  })

  it("transitionTextHasMultipleBlocks detects paragraph breaks", () => {
    expect(transitionTextHasMultipleBlocks("a\n\nb")).toBe(true)
    expect(transitionTextHasMultipleBlocks("a\nb")).toBe(false)
  })

  it("transitionTextIsExpandable only for multi-block text", () => {
    expect(transitionTextIsExpandable("短句")).toBe(false)
    expect(transitionTextIsExpandable("a\nb")).toBe(false)
    expect(transitionTextIsExpandable("a\n\nb")).toBe(true)
    expect(transitionTextIsExpandable("x".repeat(100))).toBe(false)
  })
})
