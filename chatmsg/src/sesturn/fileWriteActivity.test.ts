import { describe, expect, it } from "vitest"
import { extractPartialJsonStringField, resolveFileWriteActivity } from "./fileWriteActivity"
import type { ToolPart } from "../shared/sdk"

function createToolPart(state: unknown): ToolPart {
  return {
    id: "part_test",
    sessionID: "ses_test",
    messageID: "msg_test",
    callID: "call_test",
    type: "tool",
    tool: "write",
    state: state as ToolPart["state"],
  }
}

describe("fileWriteActivity", () => {
  it("extracts partial content from incomplete JSON raw", () => {
    const raw = '{"filePath":"report.md","content":"第一行\\n第二'
    expect(extractPartialJsonStringField(raw, "content")).toBe("第一行\n第二")
    expect(extractPartialJsonStringField(raw, "filePath")).toBe("report.md")
  })

  it("maps pending with partial content to streaming", () => {
    const part = createToolPart({
        status: "pending",
        input: {},
        raw: '{"filePath":"out/report.md","content":"# 标题\\n正文"}',
      })
    const model = resolveFileWriteActivity(part)
    expect(model?.mode).toBe("streaming")
    expect(model?.fileName).toBe("report.md")
    expect(model?.content).toContain("# 标题")
  })

  it("maps running with content to streaming", () => {
    const part = createToolPart({
        status: "running",
        input: { filePath: "a.md", content: "# 完整正文".repeat(100) },
      })
    const model = resolveFileWriteActivity(part)
    expect(model?.mode).toBe("streaming")
    expect(model?.content.length).toBeGreaterThan(10)
  })

  it("maps write_begin with path to waiting", () => {
    const part: ToolPart = {
      ...createToolPart({ status: "pending", input: {}, raw: '{"path":"out/report.md"}' }),
      tool: "write_begin",
    }
    const model = resolveFileWriteActivity(part)
    expect(model).toBeNull()
  })

  it("resolves completed content from raw when input.content is empty", () => {
    const part: ToolPart = {
      ...createToolPart({
        status: "pending",
        input: { filePath: "out/report.md" },
        raw: '{"content":"# 标题\\n正文"}',
      }),
      tool: "write_content",
    }
    const model = resolveFileWriteActivity(part)
    expect(model?.mode).toBe("streaming")
    expect(model?.content).toContain("# 标题")
  })

  it("resolves completed write_content from raw when input.content is empty", () => {
    const part: ToolPart = {
      id: "p_wc",
      sessionID: "ses",
      messageID: "msg",
      callID: "c3",
      type: "tool",
      tool: "write_content",
      state: {
        status: "completed",
        input: { path: "report.md" },
        raw: '{"content":"# Title\\nBody"}',
      },
    }
    const model = resolveFileWriteActivity(part)
    expect(model?.mode).toBe("flyfish")
    expect(model?.content).toContain("# Title")
  })

  it("maps completed md to flyfish", () => {
    const part = createToolPart({
        status: "completed",
        input: { filePath: "report.md", content: "# Done" },
      })
    const model = resolveFileWriteActivity(part)
    expect(model?.mode).toBe("flyfish")
  })
})
