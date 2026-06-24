import { describe, expect, it } from "vitest"
import {
  buildDiscussRouting,
  buildDirectChipRouting,
  buildDirectMentionRouting,
  detectMixedGroupRouting,
  resolveGroupRoutingForSubmit,
  setPendingGroupRouting,
  shouldSubmitImmediatelyWhileBusy,
} from "../src/session/groupRouting"
import { planGroupBusySubmit } from "../src/session/groupBusySubmit"

describe("detectMixedGroupRouting", () => {
  it("rejects slash + mention in same submit", () => {
    const pending = buildDiscussRouting()
    expect(detectMixedGroupRouting(pending, ["emolin"])).toMatch(/混用/)
  })

  it("allows direct chip without slash", () => {
    expect(detectMixedGroupRouting(buildDirectChipRouting("emolin"), [])).toBeNull()
  })
})

describe("shouldSubmitImmediatelyWhileBusy", () => {
  it("direct explicit routes submit while busy", () => {
    expect(shouldSubmitImmediatelyWhileBusy(buildDirectChipRouting("emolin"))).toBe(true)
  })

  it("multi-seat direct routes submit while busy", () => {
    expect(
      shouldSubmitImmediatelyWhileBusy(buildDirectMentionRouting(["emolin", "ldrone"])),
    ).toBe(true)
  })

  it("host slash routes enqueue while busy", () => {
    expect(shouldSubmitImmediatelyWhileBusy(buildDiscussRouting())).toBe(false)
  })
})

describe("planGroupBusySubmit", () => {
  it("enqueue plain text when busy", () => {
    const plan = planGroupBusySubmit("卫宁健康值不值得关注", null)
    expect(plan.action).toBe("enqueue")
  })

  it("submit direct @ while busy (mentionJump)", () => {
    setPendingGroupRouting(buildDirectMentionRouting(["emolin"]))
    const plan = planGroupBusySubmit("@emolin 请分析卫宁健康", null)
    expect(plan.action).toBe("submit")
    expect(plan.groupRouting?.mode).toBe("direct")
    expect(plan.groupRouting?.seatIds).toEqual(["emolin"])
    expect(plan.groupRouting?.utteranceKind).toBeUndefined()
  })
})

describe("resolveGroupRoutingForSubmit with mention", () => {
  it("builds direct mention routing for single seat", () => {
    const routing = resolveGroupRoutingForSubmit(null, ["lngtwo"])
    expect(routing?.mode).toBe("direct")
    expect(routing?.seatIds).toEqual(["lngtwo"])
    expect(routing?.source).toBe("mention")
  })

  it("preserves multi-seat order for relay", () => {
    const routing = resolveGroupRoutingForSubmit(null, ["emolin", "ldrone", "fundfl"])
    expect(routing?.seatIds).toEqual(["emolin", "ldrone", "fundfl"])
  })
})

describe("buildDirectChipRouting", () => {
  it("uses chip source", () => {
    expect(buildDirectChipRouting("emolin")).toMatchObject({
      mode: "direct",
      seatIds: ["emolin"],
      source: "chip",
      resolvedBy: "explicit",
    })
  })
})

describe("buildDirectMentionRouting", () => {
  it("accepts string or array without utteranceKind", () => {
    expect(buildDirectMentionRouting("a")).toMatchObject({
      mode: "direct",
      seatIds: ["a"],
      source: "mention",
      resolvedBy: "explicit",
    })
    expect(buildDirectMentionRouting("a").utteranceKind).toBeUndefined()
    expect(buildDirectMentionRouting(["a", "b"]).seatIds).toEqual(["a", "b"])
  })
})
