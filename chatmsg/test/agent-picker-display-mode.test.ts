import { describe, expect, it, beforeEach, vi } from "vitest"
import {
  resolveAgentPickerTriggerLabel,
  pickerStorageKey,
  readPickerAgent,
  writePickerAgent,
  readAgentPickerDisplayMode,
  writeAgentPickerDisplayMode,
  writePendingGroupId,
  readPendingGroupId,
  readSessionPickerGroupId,
  migratePickerStateToSession,
  clearPreSessionPickerState,
  preSessionPickerKey,
} from "../src/prompt/agentPickerDisplayMode"

const storage = new Map<string, string>()

beforeEach(() => {
  storage.clear()
  vi.stubGlobal("sessionStorage", {
    getItem: (k: string) => storage.get(k) ?? null,
    setItem: (k: string, v: string) => storage.set(k, v),
    removeItem: (k: string) => storage.delete(k),
  })
})

describe("resolveAgentPickerTriggerLabel", () => {
  it("shows agent name in single-agent mode even when group exists", () => {
    expect(
      resolveAgentPickerTriggerLabel({
        displayMode: "agent",
        groupDisplayName: "临床协作",
        agentDisplayName: "MDT秘书",
      }),
    ).toBe("MDT秘书")
  })

  it("shows group name when user explicitly picked a group", () => {
    expect(
      resolveAgentPickerTriggerLabel({
        displayMode: "group",
        groupDisplayName: "临床协作",
        agentDisplayName: "MDT秘书",
      }),
    ).toBe("临床协作")
  })

  it("falls back to group placeholder when group label missing", () => {
    expect(
      resolveAgentPickerTriggerLabel({
        displayMode: "group",
        agentDisplayName: "MDT秘书",
      }),
    ).toBe("群组会商")
  })
})

describe("pickerStorageKey", () => {
  it("uses session id when present", () => {
    expect(pickerStorageKey("ses_abc", "/w")).toBe("ses_abc")
  })

  it("uses directory-scoped pre-session key before session exists", () => {
    const dir = "/tmp/wspace-test-picker"
    expect(pickerStorageKey(undefined, dir)).toBe(`__pre_session__:${dir}`)
  })
})

describe("session picker agent persistence", () => {
  it("stores and reads agent per session id", () => {
    writePickerAgent("ses_abc", "npcx")
    expect(readPickerAgent("ses_abc")).toBe("npcx")
    expect(readPickerAgent("ses_other")).toBeNull()
  })

  it("migrates pre-session agent to real session on create", () => {
    const dir = "/tmp/wspace-migrate"
    const preKey = preSessionPickerKey(dir)!
    writePickerAgent(preKey, "npcx")
    migratePickerStateToSession(dir, "ses_new")
    expect(readPickerAgent("ses_new")).toBe("npcx")
    expect(readPickerAgent(preKey)).toBe("npcx")
    clearPreSessionPickerState(dir)
    expect(readPickerAgent(preKey)).toBeNull()
  })

  it("clears pre-session picker after explicit cleanup", () => {
    const dir = "/tmp/wspace-clear-pre"
    const preKey = preSessionPickerKey(dir)!
    writeAgentPickerDisplayMode(preKey, "group")
    writePendingGroupId(dir, "g1")
    clearPreSessionPickerState(dir)
    expect(readAgentPickerDisplayMode(preKey)).toBeNull()
    expect(readPendingGroupId(dir)).toBeNull()
  })

  it("migrates group mode without copying default agent", () => {
    const dir = "/tmp/wspace-migrate-group"
    const preKey = preSessionPickerKey(dir)!
    writeAgentPickerDisplayMode(preKey, "group")
    writePickerAgent(preKey, "build")
    writePendingGroupId(dir, "clinical-team")
    migratePickerStateToSession(dir, "ses_grp")
    expect(readAgentPickerDisplayMode("ses_grp")).toBe("group")
    expect(readSessionPickerGroupId("ses_grp")).toBe("clinical-team")
    expect(readPickerAgent("ses_grp")).toBeNull()
  })
})
