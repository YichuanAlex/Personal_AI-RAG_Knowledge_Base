import { describe, expect, it } from "vitest"
import { shouldSyncPickerAgentFromUserMessage } from "../src/session/userMessageAgentSync"

describe("shouldSyncPickerAgentFromUserMessage", () => {
  it("skips synthetic relay user turns", () => {
    const getParts = () => [{ type: "text", synthetic: true, text: "relay prompt" }]
    expect(
      shouldSyncPickerAgentFromUserMessage("msg_1", "seat-fundfl", getParts),
    ).toBe(false)
  })

  it("skips seat- agents even on real user messages", () => {
    const getParts = () => [{ type: "text", text: "@资金面验真分析师 继续" }]
    expect(
      shouldSyncPickerAgentFromUserMessage("msg_2", "seat-fundfl", getParts),
    ).toBe(false)
  })

  it("syncs normal user agent", () => {
    const getParts = () => [{ type: "text", text: "你好" }]
    expect(shouldSyncPickerAgentFromUserMessage("msg_3", "stkhds", getParts)).toBe(true)
  })
})
