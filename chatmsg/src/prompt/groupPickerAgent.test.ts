import { describe, expect, it } from "vitest"
import { resolveGroupPickerAgent, seatIdToPickerAgent } from "./groupPickerAgent"

describe("groupPickerAgent", () => {
  it("maps seat id to seat- prefixed agent", () => {
    expect(seatIdToPickerAgent("fundfl")).toBe("seat-fundfl")
    expect(seatIdToPickerAgent("seat-emolin")).toBe("seat-emolin")
  })

  it("prefers focus seat over coordinator", () => {
    expect(resolveGroupPickerAgent("fundfl", "stkhds", "build")).toBe("seat-fundfl")
  })

  it("falls back to coordinator when no focus seat", () => {
    expect(resolveGroupPickerAgent(null, "stkhds", "build")).toBe("stkhds")
  })
})
