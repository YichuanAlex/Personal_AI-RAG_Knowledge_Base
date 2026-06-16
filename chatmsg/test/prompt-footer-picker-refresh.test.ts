import { describe, expect, test, vi } from "vitest"

import { createPickerRefreshController } from "../src/prompt/promptFooterPickerRefresh"

describe("createPickerRefreshController", () => {
  test("first refresh locks ui; later refreshes run silently", async () => {
    vi.useFakeTimers()
    const ctl = createPickerRefreshController(100)
    let runs = 0

    const run = async () => {
      runs++
      await Promise.resolve()
    }

    ctl.scheduleRefresh(run, true)
    expect(ctl.uiLocked.value).toBe(true)
    await vi.runAllTimersAsync()
    expect(runs).toBe(1)
    expect(ctl.uiLocked.value).toBe(false)
    expect(ctl.initialLoading.value).toBe(false)

    ctl.scheduleRefresh(run)
    expect(ctl.uiLocked.value).toBe(false)
    await vi.advanceTimersByTimeAsync(100)
    expect(runs).toBe(2)
    expect(ctl.uiLocked.value).toBe(false)

    ctl.dispose()
    vi.useRealTimers()
  })
})
