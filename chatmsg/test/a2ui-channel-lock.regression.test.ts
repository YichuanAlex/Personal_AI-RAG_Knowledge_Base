import { afterEach, describe, expect, test } from "bun:test"
import { A2uiChannelLock } from "../src/shared/a2ui/A2uiChannelLock"

describe("A2uiChannelLock regression", () => {
  afterEach(() => A2uiChannelLock.clearAll())

  test("first acquire wins; same channel re-acquire stays acquired", () => {
    const a = A2uiChannelLock.acquire("msg_1", "text")
    expect(a.acquired).toBe(true)
    expect(a.owner).toBe("text")

    const b = A2uiChannelLock.acquire("msg_1", "text")
    expect(b.acquired).toBe(true)
    expect(b.owner).toBe("text")
  })

  test("cross-channel acquire is rejected and reports owner", () => {
    A2uiChannelLock.acquire("msg_2", "reasoning")
    const conflict = A2uiChannelLock.acquire("msg_2", "text")
    expect(conflict.acquired).toBe(false)
    expect(conflict.owner).toBe("reasoning")
  })

  test("release lets the next channel claim the lock", () => {
    A2uiChannelLock.acquire("msg_3", "reasoning")
    A2uiChannelLock.release("msg_3")
    const taken = A2uiChannelLock.acquire("msg_3", "text")
    expect(taken.acquired).toBe(true)
    expect(taken.owner).toBe("text")
  })

  test("empty / undefined messageId never acquires (degraded mode)", () => {
    const empty = A2uiChannelLock.acquire("", "text")
    expect(empty.acquired).toBe(false)
    expect(empty.owner).toBe(null)

    const nul = A2uiChannelLock.acquire(undefined, "text")
    expect(nul.acquired).toBe(false)
    expect(nul.owner).toBe(null)
  })

  test("snapshot reflects acquisitions and clears", () => {
    A2uiChannelLock.acquire("msg_a", "text")
    A2uiChannelLock.acquire("msg_b", "reasoning")
    expect(A2uiChannelLock.snapshot()).toHaveLength(2)
    A2uiChannelLock.clearAll()
    expect(A2uiChannelLock.snapshot()).toHaveLength(0)
  })

  test("peek does not acquire", () => {
    expect(A2uiChannelLock.peek("msg_4")).toBe(null)
    A2uiChannelLock.acquire("msg_4", "text")
    expect(A2uiChannelLock.peek("msg_4")).toBe("text")
  })
})
