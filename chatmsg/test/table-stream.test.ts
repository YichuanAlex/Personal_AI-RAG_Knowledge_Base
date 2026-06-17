import { describe, expect, test } from "vitest"

import {
  tableStreamContentChanged,
  tableStreamShouldFollow,
  isMainSessionFarFromBottom,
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
  test("respects user scroll by default (force follow disabled)", () => {
    expect(tableStreamShouldFollow({ ...baseState(), userScrolled: true }, false)).toBe(false)
  })

  test("respects user scroll when force follow is disabled", () => {
    expect(tableStreamShouldFollow({ ...baseState(), userScrolled: true }, false, false)).toBe(false)
  })

  test("follows when force follow is enabled", () => {
    expect(tableStreamShouldFollow({ ...baseState(), userScrolled: true }, false, true)).toBe(true)
  })

  test("follows near bottom even after user scroll", () => {
    expect(tableStreamShouldFollow({ ...baseState(), userScrolled: true }, true, false)).toBe(true)
  })
})

describe("isMainSessionFarFromBottom", () => {
  test("returns true when session scroller is far from bottom", () => {
    expect(
      isMainSessionFarFromBottom({ scrollHeight: 2000, clientHeight: 800, scrollTop: 200 }),
    ).toBe(true)
  })

  test("returns false when session scroller is near bottom", () => {
    expect(
      isMainSessionFarFromBottom({ scrollHeight: 2000, clientHeight: 800, scrollTop: 1180 }),
    ).toBe(false)
  })

  test("returns false when session is not scrollable", () => {
    expect(
      isMainSessionFarFromBottom({ scrollHeight: 800, clientHeight: 800, scrollTop: 0 }),
    ).toBe(false)
  })
})
