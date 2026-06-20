import { describe, expect, it } from "vitest"
import {
  buildDiscussRouting,
  buildDirectChipRouting,
  buildDirectMentionRouting,
  detectMixedGroupRouting,
  resolveGroupRoutingForSubmit,
  shouldSubmitImmediatelyWhileBusy,
} from "../src/session/groupRouting"
import { planGroupBusySubmit } from "../src/session/groupBusySubmit"

describe("detectMixedGroupRouting", () => {
  it("rejects slash + mention in same submit", () => {
    const pending = buildDiscussRouting()
    expect(detectMixedGroupRouting(pending, "emolin")).toMatch(/混用/)
  })

  it("allows direct chip without slash", () => {
    expect(detectMixedGroupRouting(buildDirectChipRouting("emolin"), null)).toBeNull()
  })
})

describe("shouldSubmitImmediatelyWhileBusy", () => {
  it("direct explicit routes submit while busy", () => {
    expect(shouldSubmitImmediatelyWhileBusy(buildDirectChipRouting("emolin"))).toBe(true)
  })

  it("host slash routes enqueue while busy", () => {
    expect(shouldSubmitImmediatelyWhileBusy(buildDiscussRouting())).toBe(false)
  })
})

describe("planGroupBusySubmit", () => {
  it("enqueue host slash when busy", () => {
    const plan = planGroupBusySubmit("卫宁健康值不值得关注", null)
    expect(plan.action).toBe("enqueue")
  })
})

describe("resolveGroupRoutingForSubmit with mention", () => {
  it("builds direct mention routing for lngtwo", () => {
    const routing = resolveGroupRoutingForSubmit(null, "lngtwo")
    expect(routing?.mode).toBe("direct")
    expect(routing?.seatIds).toEqual(["lngtwo"])
    expect(routing?.source).toBe("mention")
  })
})
