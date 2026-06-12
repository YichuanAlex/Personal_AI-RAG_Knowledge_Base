import { describe, expect, test } from "vitest"

import type { SessionDataStore } from "../src/session/SessionDataContext"
import { resolveActionZoneKind } from "../src/sesturn/turnActionZone"
import type { TimelineGroupEntry } from "../src/sesturn/TimelineGroupEntriesView"
import type { ToolPart } from "../src/shared/sdk/client"

function makeStore(overrides: Partial<SessionDataStore> = {}): SessionDataStore {
  return {
    session_status: {},
    message: {},
    part: {},
    ...overrides,
  } as SessionDataStore
}

function toolEntry(tool: string, callID: string): TimelineGroupEntry {
  const part = {
    id: "p1",
    type: "tool",
    tool,
    callID,
    state: { status: "running" },
  } as ToolPart
  return {
    kind: "part",
    key: "part:m1:p1",
    messageID: "m1",
    message: { id: "m1", sessionID: "s1" },
    part,
  } as TimelineGroupEntry
}

describe("turnActionZone", () => {
  test("resolveActionZoneKind defaults to confirm for await_surface", () => {
    expect(resolveActionZoneKind([toolEntry("await_surface", "c1")], makeStore(), "s1")).toBe(
      "confirm",
    )
  })

  test("resolveActionZoneKind uses question for ask_question", () => {
    expect(resolveActionZoneKind([toolEntry("ask_question", "c1")], makeStore(), "s1")).toBe(
      "question",
    )
  })

  test("resolveActionZoneKind uses permission when store has permission", () => {
    const store = makeStore({
      permission: {
        s1: [{ id: "perm1", sessionID: "s1", tool: { callID: "c1" } }],
      },
    })
    expect(resolveActionZoneKind([toolEntry("bash", "c1")], store, "s1")).toBe("permission")
  })
})
