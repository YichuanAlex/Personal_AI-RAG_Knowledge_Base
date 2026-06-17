import { describe, expect, test } from "vitest"
import {
  extractPathFromToolError,
  resolveProcessErrorSummary,
} from "../src/msgpart/tools/shared/toolErrorDisplay"

const t = (key: string) => {
  const map: Record<string, string> = {
    "ui.error.readFileFailed": "读取文件失败",
    "ui.error.writeFileFailed": "写入文件失败",
    "ui.error.operationFailed": "操作失败",
  }
  return map[key] ?? key
}

describe("extractPathFromToolError", () => {
  test("extracts path from read file error", () => {
    expect(
      extractPathFromToolError("Failed to read file: F:\\wspace\\666777.md"),
    ).toBe("F:\\wspace\\666777.md")
  })

  test("extracts path from compact read file error", () => {
    expect(
      extractPathFromToolError(
        "read file: F:\\2026\\mdt\\ihs_agtjava\\dgspace\\wspace\\666777.md",
      ),
    ).toBe("F:\\2026\\mdt\\ihs_agtjava\\dgspace\\wspace\\666777.md")
  })
})

describe("resolveProcessErrorSummary", () => {
  test("shows read file label for failed to read errors", () => {
    expect(
      resolveProcessErrorSummary(
        "Failed to read file: F:\\wspace\\666777.md",
        "read",
        t,
      ),
    ).toBe("read file: F:\\wspace\\666777.md")
  })

  test("shows read file label for compact read errors", () => {
    expect(
      resolveProcessErrorSummary(
        "read file: F:\\2026\\mdt\\ihs_agtjava\\dgspace\\wspace\\666777.md",
        "read",
        t,
      ),
    ).toBe("read file: F:\\2026\\mdt\\ihs_agtjava\\dgspace\\wspace\\666777.md")
  })

  test("falls back to tool input path for read tool", () => {
    expect(
      resolveProcessErrorSummary("permission denied", "read", t, "F:\\wspace\\a.md"),
    ).toBe("read file: F:\\wspace\\a.md")
  })

  test("maps write tool by name when no path", () => {
    expect(resolveProcessErrorSummary("permission denied", "write", t)).toBe("写入文件失败")
  })

  test("falls back to generic operation failed", () => {
    expect(resolveProcessErrorSummary("something broke", "bash", t)).toBe("操作失败")
  })
})
