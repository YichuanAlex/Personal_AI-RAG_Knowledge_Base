import { describe, expect, test } from "vitest"
import { resolveProcessErrorSummary } from "../src/msgpart/tools/shared/toolErrorDisplay"

const t = (key: string) => {
  const map: Record<string, string> = {
    "ui.error.readFileFailed": "读取文件失败",
    "ui.error.writeFileFailed": "写入文件失败",
    "ui.error.operationFailed": "操作失败",
  }
  return map[key] ?? key
}

describe("resolveProcessErrorSummary", () => {
  test("maps read file failures", () => {
    expect(
      resolveProcessErrorSummary(
        "Failed to read file: F:\\wspace\\666777.md",
        "read",
        t,
      ),
    ).toBe("读取文件失败")
  })

  test("maps write tool by name", () => {
    expect(resolveProcessErrorSummary("permission denied", "write", t)).toBe("写入文件失败")
  })

  test("falls back to generic operation failed", () => {
    expect(resolveProcessErrorSummary("something broke", "bash", t)).toBe("操作失败")
  })
})
