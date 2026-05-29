import { describe, expect, it } from "vitest"
import { extractPartialJsonStringField, resolveFileWriteActivity } from "./fileWriteActivity"
import type { ToolPart } from "../shared/sdk"

describe("fileWriteActivity", () => {
  it("extracts partial content from incomplete JSON raw", () => {
    const raw = '{"filePath":"report.md","content":"第一行\\n第二'
    expect(extractPartialJsonStringField(raw, "content")).toBe("第一行\n第二")
    expect(extractPartialJsonStringField(raw, "filePath")).toBe("report.md")
  })

  it("maps pending with partial content to streaming", () => {
    const part = {
      type: "tool",
      tool: "write",
      state: {
        status: "pending",
        input: {},
        raw: '{"filePath":"out/report.md","content":"# 标题\\n正文"}',
      },
    } as ToolPart
    const model = resolveFileWriteActivity(part)
    expect(model?.mode).toBe("streaming")
    expect(model?.fileName).toBe("report.md")
    expect(model?.content).toContain("# 标题")
  })

  it("maps running with content to streaming", () => {
    const part = {
      type: "tool",
      tool: "write",
      state: {
        status: "running",
        input: { filePath: "a.md", content: "# 完整正文".repeat(100) },
      },
    } as ToolPart
    const model = resolveFileWriteActivity(part)
    expect(model?.mode).toBe("streaming")
    expect(model?.content.length).toBeGreaterThan(10)
  })

  it("maps completed md to flyfish", () => {
    const part = {
      type: "tool",
      tool: "write",
      state: {
        status: "completed",
        input: { filePath: "report.md", content: "# Done" },
      },
    } as ToolPart
    const model = resolveFileWriteActivity(part)
    expect(model?.mode).toBe("flyfish")
  })
})
