import { describe, expect, it } from "vitest"
import { layoutMentionPopupAboveCaret } from "./composerCaretGeometry"

describe("layoutMentionPopupAboveCaret", () => {
  it("centers popup on caret and aligns beak to caret x", () => {
    const anchor = { x: 400, y: 500, height: 18 }
    const { popup, beak } = layoutMentionPopupAboveCaret(anchor, 300)

    expect(popup.position).toBe("fixed")
    expect(parseInt(popup.left!, 10)).toBe(250)
    expect(parseInt(popup.width!, 10)).toBe(300)

    const popupLeft = parseInt(popup.left!, 10)
    const beakLeft = parseInt(beak.left!, 10)
    const beakMargin = parseInt(beak.marginLeft!, 10)
    expect(popupLeft + beakLeft + beakMargin + 5).toBe(anchor.x)
  })

  it("clamps popup and beak inside viewport edges", () => {
    const anchor = { x: 20, y: 300, height: 18 }
    const { popup, beak } = layoutMentionPopupAboveCaret(anchor, 300)

    expect(parseInt(popup.left!, 10)).toBeGreaterThanOrEqual(12)
    const beakLeft = parseInt(beak.left!, 10)
    expect(beakLeft).toBeGreaterThanOrEqual(18)
  })
})
