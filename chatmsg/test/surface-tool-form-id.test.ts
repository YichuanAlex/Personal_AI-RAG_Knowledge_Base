import { describe, expect, test } from "vitest"

import {
  getSurfaceFormIdIssue,
  isPlaceholderA2uiFormId,
  pickA2uiToolFormId,
} from "../src/shared/a2ui/surfaceToolFormId"

describe("surfaceToolFormId", () => {
  test("isPlaceholderA2uiFormId", () => {
    expect(isPlaceholderA2uiFormId("unknown")).toBe(true)
    expect(isPlaceholderA2uiFormId("a2ui")).toBe(true)
    expect(isPlaceholderA2uiFormId("")).toBe(true)
    expect(isPlaceholderA2uiFormId("8.门诊记录")).toBe(false)
  })

  test("pickA2uiToolFormId prefers real formId", () => {
    expect(pickA2uiToolFormId("8.门诊记录", "outpatient_records")).toBe("8.门诊记录")
    expect(pickA2uiToolFormId("unknown", "outpatient_records")).toBe("outpatient_records")
    expect(pickA2uiToolFormId(undefined, "outpatient_records")).toBe("outpatient_records")
  })

  test("getSurfaceFormIdIssue", () => {
    expect(getSurfaceFormIdIssue(undefined)).toBe("missing")
    expect(getSurfaceFormIdIssue("unknown")).toBe("placeholder")
    expect(getSurfaceFormIdIssue("8.门诊记录")).toBe(null)
  })
})
