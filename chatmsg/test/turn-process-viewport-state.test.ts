import { describe, expect, test } from "vitest"

import { resolveProcessPanelExpanded } from "../src/sesturn/turnProcessViewportState"

describe("resolveProcessPanelExpanded", () => {
  test("auto-collapses only when process newly becomes settled", () => {
    const prev = { working: true, settled: false }
    const next = { working: true, settled: true }
    expect(resolveProcessPanelExpanded(next, prev, true)).toBe(false)
  })

  test("keeps expanded while global turn still streaming", () => {
    const prev = { working: true, settled: false }
    const next = { working: false, settled: true }
    expect(resolveProcessPanelExpanded(next, prev, true, true)).toBe(true)
  })

  test("keeps user expansion after settled is already true", () => {
    const prev = { working: true, settled: true }
    const next = { working: true, settled: true }
    expect(resolveProcessPanelExpanded(next, prev, true)).toBe(true)
  })

  test("does not force expand when action zone has pending interaction", () => {
    const prev = { working: true, settled: true }
    const next = { working: true, settled: true }
    expect(resolveProcessPanelExpanded(next, prev, false)).toBe(false)
  })

  test("collapses when turn finishes while settled", () => {
    const prev = { working: true, settled: true }
    const next = { working: false, settled: true }
    expect(resolveProcessPanelExpanded(next, prev, true)).toBe(false)
  })
})
