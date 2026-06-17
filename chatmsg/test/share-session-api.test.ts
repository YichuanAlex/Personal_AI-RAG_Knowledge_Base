import { describe, expect, test, vi, beforeEach, afterEach } from "vitest"

import { buildSharePageUrl, createSessionShare } from "../src/session/ShareSessionApi"

describe("ShareSessionApi", () => {
  beforeEach(() => {
    vi.stubGlobal("fetch", vi.fn())
    vi.stubGlobal("window", {
      location: { href: "http://localhost:5173/demo?session=ses_1" },
    })
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  test("buildSharePageUrl encodes share code and message id", () => {
    const url = buildSharePageUrl({
      shareCode: "ABC123",
      shareId: "shr_abc",
      userMessageId: "msg_1",
    })
    expect(url).toContain("shareCode=ABC123")
    expect(url).toContain("shareId=shr_abc")
    expect(url).toContain("userMessageID=msg_1")
  })

  test("createSessionShare parses Agentrt Result wrapper", async () => {
    vi.mocked(fetch).mockResolvedValue({
      ok: true,
      json: async () => ({
        code: 200,
        message: "OK",
        data: { id: "shr_1", shareCode: "X9K2M1" },
      }),
    } as Response)

    const result = await createSessionShare({
      sessionId: "ses_1",
      userId: "user_1",
    })

    expect(fetch).toHaveBeenCalledWith(
      "/agentrt/share",
      expect.objectContaining({ method: "POST", credentials: "include" }),
    )
    expect(result.shareCode).toBe("X9K2M1")
    expect(result.url).toContain("shareCode=X9K2M1")
  })

  test("createSessionShare throws on Result error code", async () => {
    vi.mocked(fetch).mockResolvedValue({
      ok: true,
      json: async () => ({
        code: 500,
        message: "Share creation failed: db error",
      }),
    } as Response)

    await expect(createSessionShare({ sessionId: "ses_1" })).rejects.toThrow(
      "Share creation failed: db error",
    )
  })
})
