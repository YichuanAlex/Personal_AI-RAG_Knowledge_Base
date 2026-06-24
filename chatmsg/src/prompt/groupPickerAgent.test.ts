import { describe, expect, it } from "vitest"
import { resolveGroupPickerAgent, seatIdToPickerAgent } from "./groupPickerAgent"

describe("groupPickerAgent", () => {
  it("maps seat id to seat- prefixed agent", () => {
    expect(seatIdToPickerAgent("fundfl")).toBe("seat-fundfl")
    expect(seatIdToPickerAgent("seat-emolin")).toBe("seat-emolin")
  })

  it("uses focus seat for skills/connectors when @ member chip active", () => {
    expect(resolveGroupPickerAgent("fundfl", "build")).toBe("seat-fundfl")
  })

  it("uses selected agent when no @ member focus", () => {
    expect(resolveGroupPickerAgent(null, "build")).toBe("build")
    expect(resolveGroupPickerAgent(undefined, "mdtms")).toBe("mdtms")
  })
})
