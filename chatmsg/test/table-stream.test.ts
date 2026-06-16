import { describe, expect, test } from "vitest"

import {
  tableStreamContentChanged,
  tableStreamShouldFollow,
  type TableScrollState,
} from "../src/markdown/table/TableStream"

const baseState = (): TableScrollState => ({
  lastRowCount: 3,
  lastColCount: 0,
  lastScrollHeight: 200,
  userScrolled: false,
})

describe("tableStreamContentChanged", () => {
  test("detects new rows", () => {
    expect(tableStreamContentChanged(baseState(), 4, 200)).toBe(true)
  })

  test("detects scroll height growth without new rows", () => {
    expect(tableStreamContentChanged(baseState(), 3, 260)).toBe(true)
  })

  test("ignores unchanged content", () => {
    expect(tableStreamContentChanged(baseState(), 3, 200)).toBe(false)
  })
})

describe("tableStreamShouldFollow", () => {
  test("follows when force follow is enabled", () => {
    expect(tableStreamShouldFollow({ ...baseState(), userScrolled: true }, false, true)).toBe(true)
  })

  test("respects user scroll when force follow is disabled", () => {
    expect(tableStreamShouldFollow({ ...baseState(), userScrolled: true }, false, false)).toBe(false)
  })

  test("follows near bottom even after user scroll", () => {
    expect(tableStreamShouldFollow({ ...baseState(), userScrolled: true }, true, false)).toBe(true)
  })
})
