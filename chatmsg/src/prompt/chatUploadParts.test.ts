import { describe, expect, test } from "bun:test"
import { CHAT_UPLOAD_MAX_FILE_BYTES } from "./chatUploadConstants"
import {
  assertAllowedUpload,
  buildDataTextPlainUrl,
  buildPromptPartsForUpload,
} from "./chatUploadParts"

describe("assertAllowedUpload", () => {
  test("rejects .doc", () => {
    expect(() => assertAllowedUpload("a.doc", 100)).toThrow(/\.docx/)
  })
  test("accepts .md", () => {
    expect(() => assertAllowedUpload("x.md", 100)).not.toThrow()
  })
  test("rejects oversize", () => {
    expect(() => assertAllowedUpload("x.txt", 999_999_999)).toThrow(/大小/)
  })
  test("rejects filename with no extension", () => {
    expect(() => assertAllowedUpload("README", 100)).toThrow(/仅支持/)
  })
  test("accepts uppercase .TXT", () => {
    expect(() => assertAllowedUpload("notes.TXT", 100)).not.toThrow()
  })
  test("accepts dotted basename (report.v2.md)", () => {
    expect(() => assertAllowedUpload("report.v2.md", 100)).not.toThrow()
  })
  test("accepts path with folder (sub/file.docx)", () => {
    expect(() => assertAllowedUpload("folder/sub/file.docx", 100)).not.toThrow()
  })
  test("accepts size exactly at CHAT_UPLOAD_MAX_FILE_BYTES", () => {
    expect(() =>
      assertAllowedUpload("x.txt", CHAT_UPLOAD_MAX_FILE_BYTES),
    ).not.toThrow()
  })
  test("rejects size CHAT_UPLOAD_MAX_FILE_BYTES + 1", () => {
    expect(() =>
      assertAllowedUpload("x.txt", CHAT_UPLOAD_MAX_FILE_BYTES + 1),
    ).toThrow(/大小/)
  })
})

test("buildDataTextPlainUrl encodes unicode", () => {
  expect(buildDataTextPlainUrl("你好")).toMatch(/^data:text\/plain;base64,/)
  expect(buildDataTextPlainUrl("你好")).not.toMatch(/-/) // not url-safe base64
})

test("buildPromptPartsForUpload order: file then user text", async () => {
  const txt = new File(["alpha"], "a.txt", { type: "text/plain" })
  const parts = await buildPromptPartsForUpload([txt], "user question", async () => "")
  expect(parts[0].type).toBe("file")
  expect(parts[parts.length - 1]).toEqual({ type: "text", text: "user question" })
})

test("buildPromptPartsForUpload docx yields text part before final user text", async () => {
  const docx = new File([""], "b.docx", {
    type: "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
  })
  const parts = await buildPromptPartsForUpload([docx], "q", async () => "BODY")
  expect(parts.length).toBe(2)
  expect(parts[0].type).toBe("text")
  if (parts[0].type === "text") {
    expect(parts[0].text).toContain("【附件：b.docx】")
    expect(parts[0].text).toContain("BODY")
  }
  expect(parts[parts.length - 1]).toEqual({ type: "text", text: "q" })
})

test("buildPromptPartsForUpload orders all text files before all docx blocks", async () => {
  const docx = new File([""], "b.docx", {
    type: "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
  })
  const txt = new File(["x"], "a.txt", { type: "text/plain" })
  const parts = await buildPromptPartsForUpload([docx, txt], "u", async () => "D")
  expect(parts.length).toBe(3)
  expect(parts[0].type).toBe("file")
  expect(parts[1].type).toBe("text")
  if (parts[1].type === "text") {
    expect(parts[1].text).toContain("【附件：b.docx】")
    expect(parts[1].text).toContain("D")
  }
  expect(parts[2]).toEqual({ type: "text", text: "u" })
})
