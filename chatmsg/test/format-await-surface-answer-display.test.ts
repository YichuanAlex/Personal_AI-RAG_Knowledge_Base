import { describe, expect, test } from "vitest"

import { formatAwaitSurfaceAnswerDisplay } from "../src/shared/a2ui/formatAwaitSurfaceAnswerDisplay"

describe("formatAwaitSurfaceAnswerDisplay", () => {
  test("formats structured failure answers from metadata", () => {
    const view = formatAwaitSurfaceAnswerDisplay({
      answers: {
        __actionDesc: ["审核不通过，退回申请"],
        __success: ["false"],
        __message: ["[参数 modifierBy 不能为空]"],
        __code: ["[50000]"],
      },
    })
    expect(view?.status).toBe("failure")
    expect(view?.statusLabel).toBe("执行失败")
    expect(view?.rows).toEqual([
      { key: "actionDesc", label: "操作", value: "审核不通过，退回申请" },
      { key: "message", label: "失败原因", value: "参数 modifierBy 不能为空" },
    ])
    expect(view?.preview).toBe("审核不通过，退回申请")
  })

  test("parses User has responded output string", () => {
    const view = formatAwaitSurfaceAnswerDisplay({
      output:
        'User has responded: __actionDesc="审核不通过，退回申请", __success="false", __message="[参数 modifierBy 不能为空]", __code="[50000]". You can now continue with the user\'s answers in mind.',
    })
    expect(view?.statusLabel).toBe("执行失败")
    expect(view?.rows[1]?.value).toBe("参数 modifierBy 不能为空")
  })

  test("parses simple labeled form fields", () => {
    const view = formatAwaitSurfaceAnswerDisplay({
      output:
        'User has responded: "退回原因"="资料不完整(文本)". You can now continue with the user\'s answers in mind.',
    })
    expect(view?.rows).toEqual([{ key: "退回原因", label: "退回原因", value: "资料不完整" }])
  })
})
