import { describe, expect, it } from "vitest"
import { shouldSyncPickerAgentFromUserMessage } from "../src/session/userMessageAgentSync"

describe("shouldSyncPickerAgentFromUserMessage", () => {
  const getParts = () => [{ type: "text", text: "你好" }]

  it("never syncs picker agent from user messages", () => {
    expect(shouldSyncPickerAgentFromUserMessage("msg_1", "stkhds", getParts)).toBe(false)
    expect(shouldSyncPickerAgentFromUserMessage("msg_2", "seat-fundfl", getParts)).toBe(false)
    expect(
      shouldSyncPickerAgentFromUserMessage("msg_3", "mdtms", () => [{ type: "text", synthetic: true, text: "relay" }]),
    ).toBe(false)
  })
})
