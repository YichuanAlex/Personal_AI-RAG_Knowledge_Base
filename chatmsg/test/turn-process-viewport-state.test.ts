import { describe, expect, test } from "vitest"

import {
  resolveProcessPanelCollapsed,
  resolveProcessPanelExpanded,
  shouldClearUserOverrideForAutoCollapse,
} from "../src/sesturn/turnProcessViewportState"

describe("resolveProcessPanelCollapsed", () => {
  test("manual collapse while streaming overrides auto expanded", () => {
    expect(
      resolveProcessPanelCollapsed({
        userOverride: false,
        canAutoCollapse: false,
        autoExpandedPref: true,
      }),
    ).toBe(true)
  })

  test("manual expand while auto collapsed overrides settle", () => {
    expect(
      resolveProcessPanelCollapsed({
        userOverride: true,
        canAutoCollapse: true,
        autoExpandedPref: false,
      }),
    ).toBe(false)
  })

  test("auto mode follows canAutoCollapse and autoExpandedPref", () => {
    expect(
      resolveProcessPanelCollapsed({
        userOverride: null,
        canAutoCollapse: true,
        autoExpandedPref: false,
      }),
    ).toBe(true)
    expect(
      resolveProcessPanelCollapsed({
        userOverride: null,
        canAutoCollapse: false,
        autoExpandedPref: false,
      }),
    ).toBe(false)
  })
})

describe("shouldClearUserOverrideForAutoCollapse", () => {
  test("clears override when process newly auto-collapses", () => {
    const prev = { working: true, settled: false }
    const next = { working: true, settled: true }
    expect(shouldClearUserOverrideForAutoCollapse(next, prev, false)).toBe(true)
  })
})

describe("resolveProcessPanelExpanded", () => {
  test("auto-collapses only when process newly becomes settled", () => {
    const prev = { working: true, settled: false }
    const next = { working: true, settled: true }
    expect(resolveProcessPanelExpanded(next, prev, true)).toBe(false)
  })

  test("keeps expanded while global turn still streaming without interaction below", () => {
    const prev = { working: true, settled: false }
    const next = { working: false, settled: true }
    expect(resolveProcessPanelExpanded(next, prev, true, true)).toBe(true)
  })

  test("globalWorking auto-collapses when interaction deliverables appear below", () => {
    const prev = { working: true, settled: false }
    const next = { working: true, settled: true }
    expect(resolveProcessPanelExpanded(next, prev, true, true, true)).toBe(false)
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

  test("collapses when global turn finishes while process already settled", () => {
    const settledWhileGlobal = { working: false, settled: true }
    expect(
      resolveProcessPanelExpanded(
        settledWhileGlobal,
        settledWhileGlobal,
        true,
        false,
        false,
        true,
      ),
    ).toBe(false)
  })

  test("clears override when global turn finishes while process settled", () => {
    const state = { working: false, settled: true }
    expect(
      shouldClearUserOverrideForAutoCollapse(state, state, false, false, true),
    ).toBe(true)
  })

  test("collapses on initial mount when already settled", () => {
    const next = { working: false, settled: true }
    expect(resolveProcessPanelExpanded(next, undefined, false)).toBe(false)
  })
})
