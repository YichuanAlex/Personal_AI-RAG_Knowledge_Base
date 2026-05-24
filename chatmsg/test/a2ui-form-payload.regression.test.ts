import { describe, expect, test } from "bun:test"
import { A2uiRender } from "../src/shared/a2ui/A2uiRender"
import { A2uiHttpConfig } from "../src/shared/a2ui/A2uiHttpConfig"
import { A2UI_ACTION_AGENT_RELY_ANSWER_KEY } from "../src/shared/types/a2ui"

describe("A2uiRender a2ui-form payload parsing", () => {
  test("plain text formId", () => {
    expect(A2uiRender.parseFormPayload("3.会诊开始确认")).toEqual({ formId: "3.会诊开始确认" })
  })

  test("JSON object with formId + data", () => {
    const out = A2uiRender.parseFormPayload(
      '{ "formId": "3.confirm", "data": { "patient": "Alice" } }',
    )
    expect(out).toEqual({ formId: "3.confirm", data: { patient: "Alice" } })
  })

  test("JSON string formId", () => {
    expect(A2uiRender.parseFormPayload('"3.confirm"')).toEqual({ formId: "3.confirm" })
  })

  test("empty payload returns null", () => {
    expect(A2uiRender.parseFormPayload("   ")).toBeNull()
  })

  test("missing formId throws", () => {
    expect(() => A2uiRender.parseFormPayload('{ "data": {} }')).toThrow()
  })

  test("comments tolerated in JSON", () => {
    const out = A2uiRender.parseFormPayload(
      '{ // pick a form\n  "formId": "x", "data": { "n": 1 } }',
    )
    expect(out).toEqual({ formId: "x", data: { n: 1 } })
  })

  test("parseFormPayload fails on trailing partial fence; lenient succeeds", () => {
    const raw = '{ "formId": "2.团队排班选择" }\n``'
    expect(() => A2uiRender.parseFormPayload(raw)).toThrow()
    expect(A2uiRender.tryParseFormPayloadLenient(raw)).toEqual({ formId: "2.团队排班选择" })
  })

  test("lenient tolerates single trailing backtick line", () => {
    const raw = '{ "formId": "x" }\n`'
    expect(A2uiRender.tryParseFormPayloadLenient(raw)).toEqual({ formId: "x" })
  })
})

describe("A2uiRender mergeFormData", () => {
  test("simple components format gets data merged shallow", () => {
    const template = { components: [{ id: "x", component: "WText" }], data: { a: 1, b: 2 } }
    const merged = A2uiRender.mergeFormData(template, { b: 99, c: 3 })
    expect(merged).toEqual({ components: template.components, data: { a: 1, b: 99, c: 3 } })
  })

  test("standard message format passes through unchanged", () => {
    const template = { version: "v0.9", createSurface: { surfaceId: "s", components: [] } }
    expect(A2uiRender.mergeFormData(template, { x: 1 })).toEqual(template)
  })

  test("undefined override is a noop", () => {
    const template = { components: [], data: { a: 1 } }
    expect(A2uiRender.mergeFormData(template)).toBe(template)
  })
})

describe("A2uiRender extractInputParams", () => {
  test("extracts inputParam from loadEventHandler.inputParams", () => {
    const template = {
      surfaceId: "illness_summary",
      components: [],
      data: {},
      loadEventHandler: {
        api: "/apimdt/api/mdt/qualification-review/case-summary/materials1",
        inputParams: [
          { source: "sessionStorage", name: "encounterId", dataType: "string", desc: "就诊ID" },
          { source: "reasoning", name: "aaa", dataType: "string", desc: "医生编号" },
        ],
      },
    }
    const result = A2uiRender.extractInputParams(template)
    expect(result).toHaveLength(2)
    expect(result!.every((r) => r.source === "reasoning")).toBe(true)
    expect(result![0].name).toBe("encounterId")
    expect(result![1].name).toBe("aaa")
  })

  test("returns null when no loadEventHandler", () => {
    const template = { surfaceId: "s", components: [], data: {} }
    expect(A2uiRender.extractInputParams(template)).toBeNull()
  })

  test("returns null when loadEventHandler has no inputParams", () => {
    const template = { surfaceId: "s", components: [], data: {}, loadEventHandler: {} }
    expect(A2uiRender.extractInputParams(template)).toBeNull()
  })

  test("returns empty array when inputParams is empty", () => {
    const template = {
      surfaceId: "s",
      components: [],
      data: {},
      loadEventHandler: { api: "/some/api", inputParams: [] },
    }
    const result = A2uiRender.extractInputParams(template)
    expect(result).toEqual([])
  })

  test("ignores source field; normalizes all rows to reasoning", () => {
    const template = {
      surfaceId: "s",
      components: [],
      data: {},
      loadEventHandler: {
        api: "/some/api",
        inputParams: [
          { source: "sessionStorage", name: "x", dataType: "string", desc: "d" },
          { source: "invalid_source", name: "y", dataType: "string", desc: "d" },
        ],
      },
    }
    const result = A2uiRender.extractInputParams(template)
    expect(result).toHaveLength(2)
    expect(result!.map((r) => r.name)).toEqual(["x", "y"])
    expect(result!.every((r) => r.source === "reasoning")).toBe(true)
  })
})

describe("A2uiRender extractA2uiParams", () => {
  test("extracts a2uiParams with name, desc, optional dataType (always reasoning)", () => {
    const template = {
      surfaceId: "s",
      components: [],
      data: {},
      loadEventHandler: {
        api: "/api/x",
        a2uiParams: [
          { name: "patientName", desc: "患者姓名", source: "reasoning", dataType: "string" },
          { name: "age", desc: "年龄" },
        ],
      },
    }
    const result = A2uiRender.extractA2uiParams(template)
    expect(result).toHaveLength(2)
    expect(result![0]).toEqual({
      source: "reasoning",
      name: "patientName",
      dataType: "string",
      desc: "患者姓名",
    })
    expect(result![1]).toEqual({
      source: "reasoning",
      name: "age",
      dataType: "string",
      desc: "年龄",
    })
  })

  test("returns null when loadEventHandler or a2uiParams missing", () => {
    expect(A2uiRender.extractA2uiParams({ surfaceId: "s" })).toBeNull()
    expect(A2uiRender.extractA2uiParams({ loadEventHandler: {} })).toBeNull()
  })

  test("returns empty array when a2uiParams is empty", () => {
    const template = {
      loadEventHandler: { a2uiParams: [] },
    }
    expect(A2uiRender.extractA2uiParams(template)).toEqual([])
  })

  test("drops sessionStorage and invalid source; only reasoning-backed rows", () => {
    const template = {
      loadEventHandler: {
        a2uiParams: [
          { name: "fromSession", desc: "ignored", source: "sessionStorage", dataType: "string" },
          { name: "bad", desc: "x", source: "invalid" },
          { name: "", desc: "no name" },
          { name: "noDesc", desc: "   " },
          { name: "fromReasoning", desc: "ok", source: "reasoning" },
          { name: "implicitReasoning", desc: "no source field" },
        ],
      },
    }
    const result = A2uiRender.extractA2uiParams(template)
    expect(result).toHaveLength(2)
    expect(result!.map((r) => r.name)).toEqual(["fromReasoning", "implicitReasoning"])
    expect(result!.every((r) => r.source === "reasoning")).toBe(true)
  })
})

describe("A2uiRender extractSessionCtxParams", () => {
  test("parses object entries with name", () => {
    const template = { sessionCtxParams: [{ name: "encounterId" }, { name: "patientId" }] }
    expect(A2uiRender.extractSessionCtxParams(template)).toEqual([
      { name: "encounterId" },
      { name: "patientId" },
    ])
  })

  test("parses string entries as names", () => {
    expect(A2uiRender.extractSessionCtxParams({ sessionCtxParams: ["encounterId", "patientId"] })).toEqual([
      { name: "encounterId" },
      { name: "patientId" },
    ])
  })

  test("returns null when missing or empty", () => {
    expect(A2uiRender.extractSessionCtxParams({})).toBeNull()
    expect(A2uiRender.extractSessionCtxParams({ sessionCtxParams: [] })).toBeNull()
    expect(A2uiRender.extractSessionCtxParams({ sessionCtxParams: [{ foo: 1 }] })).toBeNull()
  })
})

describe("A2uiRender extractSessionCtxOutParams", () => {
  test("parses object entries with name", () => {
    const template = { sessionCtxOutParams: [{ name: "arrangementId" }, { name: "fooId" }] }
    expect(A2uiRender.extractSessionCtxOutParams(template)).toEqual([
      { name: "arrangementId" },
      { name: "fooId" },
    ])
  })

  test("parses string entries as names", () => {
    expect(A2uiRender.extractSessionCtxOutParams({ sessionCtxOutParams: ["a", "b"] })).toEqual([
      { name: "a" },
      { name: "b" },
    ])
  })

  test("returns null when missing or empty", () => {
    expect(A2uiRender.extractSessionCtxOutParams({})).toBeNull()
    expect(A2uiRender.extractSessionCtxOutParams({ sessionCtxOutParams: [] })).toBeNull()
    expect(A2uiRender.extractSessionCtxOutParams({ sessionCtxOutParams: [{ foo: 1 }] })).toBeNull()
  })
})

describe("A2uiRender findFirstValueByKeyDeep", () => {
  test("finds nested property", () => {
    expect(A2uiRender.findFirstValueByKeyDeep({ arrangement: { arrangementId: "AID-1" } }, "arrangementId")).toBe(
      "AID-1",
    )
  })

  test("finds inside array elements", () => {
    expect(A2uiRender.findFirstValueByKeyDeep({ rows: [{ arrangementId: "x" }, { arrangementId: "y" }] }, "arrangementId")).toBe(
      "x",
    )
  })

  test("prefers own property before recursing (shallower wins among siblings scan)", () => {
    expect(
      A2uiRender.findFirstValueByKeyDeep(
        { nest: { arrangementId: "inner" }, arrangementId: "root" },
        "arrangementId",
      ),
    ).toBe("root")
  })

  test("returns undefined when key missing", () => {
    expect(A2uiRender.findFirstValueByKeyDeep({ a: 1 }, "missing")).toBeUndefined()
  })

  test("handles circular reference without throwing", () => {
    const obj: Record<string, unknown> = { other: 1 }
    obj.self = obj
    expect(() => A2uiRender.findFirstValueByKeyDeep(obj, "nope")).not.toThrow()
    expect(A2uiRender.findFirstValueByKeyDeep(obj, "nope")).toBeUndefined()
  })
})

describe("A2uiRender mergeAgentrtSessionStoragePatch", () => {
  test("merges patch into existing agentrt JSON", () => {
    const originalSessionStorage = globalThis.sessionStorage
    const store: Record<string, string> = { agentrt: JSON.stringify({ encounterId: "E1" }) }
    Object.defineProperty(globalThis, "sessionStorage", {
      value: {
        getItem: (key: string) => store[key] ?? null,
        setItem: (key: string, value: string) => {
          store[key] = value
        },
      },
      configurable: true,
    })

    A2uiRender.mergeAgentrtSessionStoragePatch({ arrangementId: "A99" })
    const parsed = JSON.parse(store.agentrt)
    expect(parsed.encounterId).toBe("E1")
    expect(parsed.arrangementId).toBe("A99")

    Object.defineProperty(globalThis, "sessionStorage", {
      value: originalSessionStorage,
      configurable: true,
    })
  })

  test("no-op when patch empty", () => {
    const originalSessionStorage = globalThis.sessionStorage
    const store: Record<string, string> = {}
    let setCalls = 0
    Object.defineProperty(globalThis, "sessionStorage", {
      value: {
        getItem: (key: string) => store[key] ?? null,
        setItem: () => {
          setCalls += 1
        },
      },
      configurable: true,
    })

    A2uiRender.mergeAgentrtSessionStoragePatch({})
    expect(setCalls).toBe(0)

    Object.defineProperty(globalThis, "sessionStorage", {
      value: originalSessionStorage,
      configurable: true,
    })
  })
})

describe("A2uiRender buildSessionCtxFromAgentrt", () => {
  test("fills sessionCtx from agentrt by sessionCtxParams names", () => {
    const originalSessionStorage = globalThis.sessionStorage
    const agentrtData = { encounterId: "ENC-001", patientId: "PAT-002" }
    const store: Record<string, string> = { agentrt: JSON.stringify(agentrtData) }
    Object.defineProperty(globalThis, "sessionStorage", {
      value: {
        getItem: (key: string) => store[key] ?? null,
        setItem: (key: string, value: string) => { store[key] = value },
      },
      configurable: true,
    })

    const ctx = A2uiRender.buildSessionCtxFromAgentrt([
      { name: "encounterId" },
      { name: "patientId" },
    ])
    expect(ctx.encounterId).toBe("ENC-001")
    expect(ctx.patientId).toBe("PAT-002")

    Object.defineProperty(globalThis, "sessionStorage", {
      value: originalSessionStorage,
      configurable: true,
    })
  })

  test("missing agentrt key yields null values", () => {
    const originalSessionStorage = globalThis.sessionStorage
    const store: Record<string, string> = {}
    Object.defineProperty(globalThis, "sessionStorage", {
      value: {
        getItem: (key: string) => store[key] ?? null,
        setItem: (key: string, value: string) => { store[key] = value },
      },
      configurable: true,
    })

    const ctx = A2uiRender.buildSessionCtxFromAgentrt([{ name: "missingKey" }])
    expect(ctx.missingKey).toBeNull()

    Object.defineProperty(globalThis, "sessionStorage", {
      value: originalSessionStorage,
      configurable: true,
    })
  })

  test("missing property within agentrt yields null for that name", () => {
    const originalSessionStorage = globalThis.sessionStorage
    const agentrtData = { encounterId: "ENC-001" }
    const store: Record<string, string> = { agentrt: JSON.stringify(agentrtData) }
    Object.defineProperty(globalThis, "sessionStorage", {
      value: {
        getItem: (key: string) => store[key] ?? null,
        setItem: (key: string, value: string) => { store[key] = value },
      },
      configurable: true,
    })

    const ctx = A2uiRender.buildSessionCtxFromAgentrt([
      { name: "encounterId" },
      { name: "patientId" },
    ])
    expect(ctx.encounterId).toBe("ENC-001")
    expect(ctx.patientId).toBeNull()

    Object.defineProperty(globalThis, "sessionStorage", {
      value: originalSessionStorage,
      configurable: true,
    })
  })

  test("null entries returns empty object", () => {
    expect(A2uiRender.buildSessionCtxFromAgentrt(null)).toEqual({})
  })
})

describe("A2uiRender fetchFormTemplate", () => {
  test("GET URL 携带 A2uiHttpConfig 的 /agentrt 前缀、directory 与 agent 查询参数", async () => {
    const originalFetch = globalThis.fetch
    const prevPrefix = A2uiHttpConfig.prefix
    const prevDir = A2uiHttpConfig.getDirectory
    let capturedUrl = ""
    A2uiHttpConfig.prefix = "/agentrt"
    A2uiHttpConfig.getDirectory = () => "/work/proj"
    globalThis.fetch = async (input: string | URL | Request) => {
      capturedUrl = typeof input === "string" ? input : input.toString()
      return new Response(JSON.stringify({ formId: "my-form", bundleId: null, content: {} }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      })
    }

    await A2uiRender.fetchFormTemplate("my-form", { agent: "coordinator" })

    expect(capturedUrl.startsWith("/agentrt/a2ui-template/")).toBe(true)
    expect(capturedUrl).toContain(encodeURIComponent("my-form"))
    expect(capturedUrl).toContain("directory=%2Fwork%2Fproj")
    expect(capturedUrl).toContain("agent=coordinator")

    A2uiHttpConfig.prefix = prevPrefix
    A2uiHttpConfig.getDirectory = prevDir
    globalThis.fetch = originalFetch
  })
})

describe("A2uiRender buildBusinessParamsViaReasoning", () => {
  test("POST body uses formId and all inputParams as source reasoning", async () => {
    const originalFetch = globalThis.fetch
    let posted: any
    globalThis.fetch = async (input: string | URL | Request, init?: RequestInit) => {
      const url = typeof input === "string" ? input : input.toString()
      if (url.includes("/a2ui-template/reasoning")) {
        posted = JSON.parse(init?.body as string)
        return new Response(JSON.stringify({
          values: { doctorCode: "D-123", encounterId: "from-llm" },
          errors: [],
        }), { status: 200, headers: { "Content-Type": "application/json" } })
      }
      return new Response("not found", { status: 404 })
    }

    const inputParams = [
      { source: "sessionStorage" as const, name: "encounterId", dataType: "string" as const, desc: "就诊ID" },
      { source: "reasoning" as const, name: "doctorCode", dataType: "string" as const, desc: "医生编号" },
    ]
    const business = await A2uiRender.buildBusinessParamsViaReasoning(inputParams, "form-99")

    expect(posted.formId).toBe("form-99")
    expect(posted.inputParams).toHaveLength(2)
    expect(posted.inputParams.every((p: { source: string }) => p.source === "reasoning")).toBe(true)
    expect(business.encounterId).toBe("from-llm")
    expect(business.doctorCode).toBe("D-123")

    globalThis.fetch = originalFetch
  })

  test("reasoning POST URL 携带 A2uiHttpConfig 的 /agentrt 前缀与 directory", async () => {
    const originalFetch = globalThis.fetch
    const prevPrefix = A2uiHttpConfig.prefix
    const prevDir = A2uiHttpConfig.getDirectory
    let capturedUrl = ""
    A2uiHttpConfig.prefix = "/agentrt"
    A2uiHttpConfig.getDirectory = () => "/work/proj"
    globalThis.fetch = async (input: string | URL | Request) => {
      capturedUrl = typeof input === "string" ? input : input.toString()
      if (capturedUrl.includes("/a2ui-template/reasoning")) {
        return new Response(JSON.stringify({ values: { x: "y" }, errors: [] }), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        })
      }
      return new Response("not found", { status: 404 })
    }

    await A2uiRender.buildBusinessParamsViaReasoning(
      [{ source: "reasoning", name: "x", dataType: "string", desc: "d" }],
      "form-r",
    )

    expect(capturedUrl).toBe("/agentrt/a2ui-template/reasoning?directory=%2Fwork%2Fproj")

    A2uiHttpConfig.prefix = prevPrefix
    A2uiHttpConfig.getDirectory = prevDir
    globalThis.fetch = originalFetch
  })

  test("reasoning API failure degrades all params to null", async () => {
    const originalFetch = globalThis.fetch
    globalThis.fetch = async () => new Response("error", { status: 500 })

    const inputParams = [
      { source: "reasoning" as const, name: "failedParam", dataType: "string" as const, desc: "推理失败参数" },
    ]
    const business = await A2uiRender.buildBusinessParamsViaReasoning(inputParams, "f1")
    expect(business.failedParam).toBeNull()

    globalThis.fetch = originalFetch
  })

  test("errors array forces named keys to null", async () => {
    const originalFetch = globalThis.fetch
    globalThis.fetch = async () => new Response(JSON.stringify({
      values: {},
      errors: [{ name: "x", message: "bad" }],
    }), { status: 200, headers: { "Content-Type": "application/json" } })

    const inputParams = [
      { source: "reasoning" as const, name: "x", dataType: "string" as const, desc: "d" },
    ]
    const business = await A2uiRender.buildBusinessParamsViaReasoning(inputParams, "f1")
    expect(business.x).toBeNull()

    globalThis.fetch = originalFetch
  })
})

describe("A2uiRender applyA2uiParamsToDataModel", () => {
  test("calls reasoning then processMessages per path", async () => {
    const originalFetch = globalThis.fetch
    globalThis.fetch = async (input: string | URL | Request, init?: RequestInit) => {
      const url = typeof input === "string" ? input : input.toString()
      if (url.includes("/a2ui-template/reasoning")) {
        return new Response(JSON.stringify({
          values: { fieldA: "hello" },
          errors: [],
        }), { status: 200, headers: { "Content-Type": "application/json" } })
      }
      return new Response("not found", { status: 404 })
    }

    const messages: unknown[] = []
    const processor = {
      processMessages: (msgs: unknown[]) => {
        messages.push(...msgs)
      },
    }

    await A2uiRender.applyA2uiParamsToDataModel(processor, "surf-1", [
      { source: "reasoning", name: "fieldA", dataType: "string", desc: "d" },
    ], "form-x")

    expect(messages).toHaveLength(1)
    expect(messages[0]).toEqual({
      version: "v0.9",
      updateDataModel: { surfaceId: "surf-1", path: "fieldA", value: "hello" },
    })

    globalThis.fetch = originalFetch
  })
})

/** Bun 测试环境无 DOM 时用最小 HTMLElement stub */
function stubContainer(attrs: Record<string, string>): HTMLElement {
  return {
    getAttribute: (name: string) => attrs[name] ?? null,
  } as unknown as HTMLElement
}

describe("A2uiRender resolveActionCallbackSurfaceId", () => {
  test("prefers trimmed actionInfo.surfaceId over data-a2ui-surface-id and data-a2ui-id", () => {
    const el = stubContainer({
      "data-a2ui-surface-id": "tpl-surf",
      "data-a2ui-id": "dom-surf",
    })
    expect(A2uiRender.resolveActionCallbackSurfaceId({ surfaceId: " action-surf " }, el)).toBe("action-surf")
  })

  test("falls back to data-a2ui-surface-id (template surfaceId) before data-a2ui-id", () => {
    const el = stubContainer({
      "data-a2ui-surface-id": "tpl-surf",
      "data-a2ui-id": "dom-surf",
    })
    expect(A2uiRender.resolveActionCallbackSurfaceId({}, el)).toBe("tpl-surf")
  })

  test("falls back to data-a2ui-id when template surfaceId attr missing", () => {
    const el = stubContainer({ "data-a2ui-id": "dom-surf" })
    expect(A2uiRender.resolveActionCallbackSurfaceId({}, el)).toBe("dom-surf")
  })

  test("returns empty when none set", () => {
    const el = stubContainer({})
    expect(A2uiRender.resolveActionCallbackSurfaceId({}, el)).toBe("")
  })
})

describe("A2uiRender buildActionReplyAnswers", () => {
  test("success builds __actionDesc/__success/__code/__data", () => {
    const answers = A2uiRender.buildActionReplyAnswers(
      { actionDesc: " 提交会诊确认 ", actionName: "submit" },
      { code: 20000, data: { patientId: "P-1", count: 3 } },
      true,
    )
    expect(answers["__actionDesc"]).toEqual(["提交会诊确认"])
    expect(answers["__success"]).toEqual(["true"])
    expect(answers["__code"]).toEqual(["20000"])
    expect(answers["__data"]).toBeDefined()
    expect(JSON.parse(answers["__data"][0])).toEqual({ patientId: "P-1", count: 3 })
    expect(answers["__message"]).toBeUndefined()
  })

  test("failure builds __success=false and __code/__message instead of __data", () => {
    const answers = A2uiRender.buildActionReplyAnswers(
      { actionDesc: "尝试操作" },
      { code: 40001, message: "patient missing" },
      false,
    )
    expect(answers["__success"]).toEqual(["false"])
    expect(answers["__code"]).toEqual(["40001"])
    expect(answers["__message"]).toEqual(["patient missing"])
    expect(answers["__data"]).toBeUndefined()
  })

  test("missing actionDesc omits __actionDesc key", () => {
    const answers = A2uiRender.buildActionReplyAnswers({ actionName: "x" }, { code: 20000, data: {} }, true)
    expect(answers["__actionDesc"]).toBeUndefined()
    expect(answers["__success"]).toEqual(["true"])
  })

  test("array data still stringified into __data", () => {
    const answers = A2uiRender.buildActionReplyAnswers({}, { code: 20000, data: [1, 2, 3] }, true)
    expect(JSON.parse(answers["__data"][0])).toEqual([1, 2, 3])
  })

  test("agentRely string trims into dedicated rely answer key", () => {
    const answers = A2uiRender.buildActionReplyAnswers(
      {},
      { code: 20000, data: {}, agentRely: "  line1\nline2 " },
      true,
    )
    expect(answers[A2UI_ACTION_AGENT_RELY_ANSWER_KEY]).toEqual(["line1\nline2"])
  })

  test("agentRely object JSON.stringify into dedicated rely answer key", () => {
    const answers = A2uiRender.buildActionReplyAnswers(
      {},
      { code: 20000, data: {}, agentRely: { k: 1 } },
      true,
    )
    expect(answers[A2UI_ACTION_AGENT_RELY_ANSWER_KEY]).toEqual([JSON.stringify({ k: 1 })])
  })

  test("failure path still carries agentRely in dedicated key", () => {
    const answers = A2uiRender.buildActionReplyAnswers(
      {},
      { code: 40001, message: "x", agentRely: "hint" },
      false,
    )
    expect(answers[A2UI_ACTION_AGENT_RELY_ANSWER_KEY]).toEqual(["hint"])
    expect(answers["__data"]).toBeUndefined()
  })

  test("omits dedicated rely key when agentRely missing, null, or whitespace-only", () => {
    expect(
      A2uiRender.buildActionReplyAnswers({}, { code: 20000, data: {} }, true)[
        A2UI_ACTION_AGENT_RELY_ANSWER_KEY
      ],
    ).toBeUndefined()
    expect(
      A2uiRender.buildActionReplyAnswers({}, { code: 20000, data: {}, agentRely: "   " }, true)[
        A2UI_ACTION_AGENT_RELY_ANSWER_KEY
      ],
    ).toBeUndefined()
    expect(
      A2uiRender.buildActionReplyAnswers({}, { code: 20000, data: {}, agentRely: null }, true)[
        A2UI_ACTION_AGENT_RELY_ANSWER_KEY
      ],
    ).toBeUndefined()
  })
})

describe("A2uiRender createActionCallback surface reply", () => {
  test("on success: writes data fields to dataModel and POSTs structured answers", async () => {
    const w = globalThis as any
    if (typeof w.window === "undefined") w.window = globalThis

    const originalFetch = globalThis.fetch
    const prevStore = w.window.__a2ui_surface_store
    w.window.__a2ui_surface_store = {
      default: [{ id: "ses_req_xyz", surfaceId: "surf-match" }],
    }

    let replyUrl = ""
    let replyBody: any
    globalThis.fetch = async (input: string | URL | Request, init?: RequestInit) => {
      const url = typeof input === "string" ? input : input.toString()
      if (url.includes("/surface/") && url.includes("/reply")) {
        replyUrl = url
        replyBody = JSON.parse(init?.body as string)
        return new Response(JSON.stringify(true), { status: 200, headers: { "Content-Type": "application/json" } })
      }
      return new Response("no", { status: 404 })
    }

    const el = stubContainer({ "data-a2ui-id": "surf-match" })
    const updateMessages: any[] = []
    const processor = {
      processMessages: (msgs: any[]) => {
        updateMessages.push(...msgs)
      },
    }
    const cb = A2uiRender.createActionCallback(el, processor)
    cb(
      { actionName: "submit", actionDesc: "提交会诊确认" },
      { code: 20000, data: { "/path/a": "val1", n: 2 }, agentRely: "会诊依赖说明" },
    )

    await new Promise((r) => setTimeout(r, 30))
    expect(replyUrl).toContain("/surface/ses_req_xyz/reply")
    expect(replyBody.answers["__actionDesc"]).toEqual(["提交会诊确认"])
    expect(replyBody.answers["__success"]).toEqual(["true"])
    expect(replyBody.answers["__code"]).toEqual(["20000"])
    expect(JSON.parse(replyBody.answers["__data"][0])).toEqual({ "/path/a": "val1", n: 2 })
    expect(replyBody.answers[A2UI_ACTION_AGENT_RELY_ANSWER_KEY]).toEqual(["会诊依赖说明"])

    // dataModel 更新：每个 data 顶层 key 一条 updateDataModel 消息
    const updates = updateMessages.filter((m) => m?.updateDataModel)
    expect(updates).toHaveLength(2)
    expect(updates[0].updateDataModel).toMatchObject({ surfaceId: "surf-match", path: "/path/a", value: "val1" })
    expect(updates[1].updateDataModel).toMatchObject({ surfaceId: "surf-match", path: "n", value: 2 })

    w.window.__a2ui_surface_store = prevStore
    globalThis.fetch = originalFetch
  })

  test("on success: sessionCtxOutParams deep values merge into sessionStorage agentrt", async () => {
    const w = globalThis as any
    if (typeof w.window === "undefined") w.window = globalThis

    const originalFetch = globalThis.fetch
    const originalSessionStorage = globalThis.sessionStorage
    const ssStore: Record<string, string> = { agentrt: JSON.stringify({ applicationId: "APP-1" }) }
    Object.defineProperty(globalThis, "sessionStorage", {
      value: {
        getItem: (key: string) => ssStore[key] ?? null,
        setItem: (key: string, value: string) => {
          ssStore[key] = value
        },
      },
      configurable: true,
    })

    const prevStore = w.window.__a2ui_surface_store
    w.window.__a2ui_surface_store = {
      default: [{ id: "ses_req_out", surfaceId: "surf-out" }],
    }

    globalThis.fetch = async (input: string | URL | Request) => {
      const url = typeof input === "string" ? input : input.toString()
      if (url.includes("/surface/") && url.includes("/reply")) {
        return new Response(JSON.stringify(true), { status: 200, headers: { "Content-Type": "application/json" } })
      }
      return new Response("no", { status: 404 })
    }

    const el = stubContainer({ "data-a2ui-id": "surf-out" })
    ;(el as any).__a2ui_raw_template = {
      sessionCtxOutParams: [{ name: "arrangementId", type: "string", desc: "排期ID" }],
    }
    const processor = { processMessages: () => {} }

    const cb = A2uiRender.createActionCallback(el, processor)
    cb(
      { actionDesc: "排期" },
      { code: 20000, data: { arrangement: { arrangementId: "ARR-42" }, extra: 1 } },
    )

    await new Promise((r) => setTimeout(r, 30))
    const agentrt = JSON.parse(ssStore.agentrt)
    expect(agentrt.applicationId).toBe("APP-1")
    expect(agentrt.arrangementId).toBe("ARR-42")

    Object.defineProperty(globalThis, "sessionStorage", {
      value: originalSessionStorage,
      configurable: true,
    })
    w.window.__a2ui_surface_store = prevStore
    globalThis.fetch = originalFetch
  })

  test("on failure (code != 20000): no dataModel write, reply carries failure metadata", async () => {
    const w = globalThis as any
    if (typeof w.window === "undefined") w.window = globalThis

    const originalFetch = globalThis.fetch
    const prevStore = w.window.__a2ui_surface_store
    w.window.__a2ui_surface_store = {
      default: [{ id: "ses_req_fail", surfaceId: "surf-fail" }],
    }

    let replyBody: any
    globalThis.fetch = async (input: string | URL | Request, init?: RequestInit) => {
      const url = typeof input === "string" ? input : input.toString()
      if (url.includes("/surface/") && url.includes("/reply")) {
        replyBody = JSON.parse(init?.body as string)
        return new Response(JSON.stringify(true), { status: 200, headers: { "Content-Type": "application/json" } })
      }
      return new Response("no", { status: 404 })
    }

    const el = stubContainer({ "data-a2ui-id": "surf-fail" })
    const updateMessages: any[] = []
    const processor = {
      processMessages: (msgs: any[]) => {
        updateMessages.push(...msgs)
      },
    }
    const cb = A2uiRender.createActionCallback(el, processor)
    cb({ actionDesc: "尝试操作" }, { code: 40001, message: "patient missing" })

    await new Promise((r) => setTimeout(r, 30))
    expect(replyBody.answers["__success"]).toEqual(["false"])
    expect(replyBody.answers["__code"]).toEqual(["40001"])
    expect(replyBody.answers["__message"]).toEqual(["patient missing"])
    expect(replyBody.answers["__data"]).toBeUndefined()
    expect(updateMessages.filter((m) => m?.updateDataModel)).toHaveLength(0)

    w.window.__a2ui_surface_store = prevStore
    globalThis.fetch = originalFetch
  })

  test("uses template surfaceId from data-a2ui-surface-id for reply (template mode)", async () => {
    const w = globalThis as any
    if (typeof w.window === "undefined") w.window = globalThis

    const originalFetch = globalThis.fetch
    const prevStore = w.window.__a2ui_surface_store
    w.window.__a2ui_surface_store = {
      default: [{ id: "ses_req_tpl", surfaceId: "consult_start_confirm" }],
    }

    let replyUrl = ""
    globalThis.fetch = async (input: string | URL | Request, init?: RequestInit) => {
      const url = typeof input === "string" ? input : input.toString()
      if (url.includes("/surface/") && url.includes("/reply")) {
        replyUrl = url
        void init
        return new Response(JSON.stringify(true), { status: 200, headers: { "Content-Type": "application/json" } })
      }
      return new Response("no", { status: 404 })
    }

    // 模板模式：data-a2ui-id 是位置索引，不能匹配 store；data-a2ui-surface-id 才能命中
    const el = stubContainer({
      "data-a2ui-id": "a2ui-plain-0",
      "data-a2ui-surface-id": "consult_start_confirm",
    })
    const processor = { processMessages: (_msgs: unknown[]) => {} }
    const cb = A2uiRender.createActionCallback(el, processor)
    cb({ actionName: "submit", actionDesc: "确认" }, { code: 20000, data: {} })

    await new Promise((r) => setTimeout(r, 30))
    expect(replyUrl).toContain("/surface/ses_req_tpl/reply")

    w.window.__a2ui_surface_store = prevStore
    globalThis.fetch = originalFetch
  })

  test("falls back to data-a2ui-form-id when SurfaceRequest still uses formId (filename stem)", async () => {
    const w = globalThis as any
    if (typeof w.window === "undefined") w.window = globalThis

    const originalFetch = globalThis.fetch
    const prevStore = w.window.__a2ui_surface_store
    const formId = "3.会诊开始确认"
    w.window.__a2ui_surface_store = {
      default: [{ id: "ses_req_formid", surfaceId: formId }],
    }

    let replyUrl = ""
    globalThis.fetch = async (input: string | URL | Request, init?: RequestInit) => {
      const url = typeof input === "string" ? input : input.toString()
      if (url.includes("/surface/") && url.includes("/reply")) {
        replyUrl = url
        void init
        return new Response(JSON.stringify(true), { status: 200, headers: { "Content-Type": "application/json" } })
      }
      return new Response("no", { status: 404 })
    }

    const el = stubContainer({
      "data-a2ui-surface-id": "consult_start_confirm",
      "data-a2ui-form-id": formId,
    })
    const processor = { processMessages: (_msgs: unknown[]) => {} }
    const cb = A2uiRender.createActionCallback(el, processor)
    cb({ actionDesc: "动作" }, { code: 20000, data: {} })

    await new Promise((r) => setTimeout(r, 30))
    expect(replyUrl).toContain("/surface/ses_req_formid/reply")

    w.window.__a2ui_surface_store = prevStore
    globalThis.fetch = originalFetch
  })

  test("does not POST reply when surfaceId cannot be resolved", async () => {
    const w = globalThis as any
    if (typeof w.window === "undefined") w.window = globalThis

    const originalFetch = globalThis.fetch
    const prevStore = w.window.__a2ui_surface_store
    w.window.__a2ui_surface_store = {
      default: [{ id: "ses_req_xyz", surfaceId: "surf-match" }],
    }

    let replyCalls = 0
    globalThis.fetch = async (input: string | URL | Request) => {
      const url = typeof input === "string" ? input : input.toString()
      if (url.includes("/surface/") && url.includes("/reply")) replyCalls++
      return new Response("no", { status: 404 })
    }

    const el = stubContainer({})
    const processor = { processMessages: (_msgs: unknown[]) => {} }
    const cb = A2uiRender.createActionCallback(el, processor)
    cb({}, { code: 20000, data: { x: "y" } })

    await new Promise((r) => setTimeout(r, 30))
    expect(replyCalls).toBe(0)

    w.window.__a2ui_surface_store = prevStore
    globalThis.fetch = originalFetch
  })

  test("actionType load: skips reply, clearSurfaces, and processMessages dataModel sync", async () => {
    const w = globalThis as any
    if (typeof w.window === "undefined") w.window = globalThis

    const originalFetch = globalThis.fetch
    const prevStore = w.window.__a2ui_surface_store
    w.window.__a2ui_surface_store = {
      default: [{ id: "ses_req_load", surfaceId: "surf-load" }],
    }

    let replyCalls = 0
    globalThis.fetch = async (input: string | URL | Request) => {
      const url = typeof input === "string" ? input : input.toString()
      if (url.includes("/surface/") && url.includes("/reply")) replyCalls++
      return new Response(JSON.stringify(true), { status: 200, headers: { "Content-Type": "application/json" } })
    }

    const el = stubContainer({ "data-a2ui-id": "surf-load" })
    const clearCalls: string[] = []
    const processCalls: unknown[][] = []
    const processor = {
      processMessages: (msgs: unknown[]) => {
        processCalls.push(msgs)
      },
      clearSurfaces: (id?: string) => {
        clearCalls.push(id ?? "<all>")
      },
    }
    const cb = A2uiRender.createActionCallback(el, processor)
    cb({ actionType: "load", actionDesc: "初始数据加载" }, { code: 20000, data: { x: 1 } })

    await new Promise((r) => setTimeout(r, 30))
    expect(replyCalls).toBe(0)
    expect(clearCalls).toEqual([])
    expect(processCalls).toHaveLength(0)

    w.window.__a2ui_surface_store = prevStore
    globalThis.fetch = originalFetch
  })

  test("reply URL 携带 A2uiHttpConfig 注入的 /agentrt 前缀与 directory", async () => {
    const w = globalThis as any
    if (typeof w.window === "undefined") w.window = globalThis

    const originalFetch = globalThis.fetch
    const prevStore = w.window.__a2ui_surface_store
    const prevPrefix = A2uiHttpConfig.prefix
    const prevDir = A2uiHttpConfig.getDirectory

    w.window.__a2ui_surface_store = {
      default: [{ id: "ses_req_pref", surfaceId: "surf-pref" }],
    }
    A2uiHttpConfig.prefix = "/agentrt"
    A2uiHttpConfig.getDirectory = () => "/work/proj"

    let replyUrl = ""
    globalThis.fetch = async (input: string | URL | Request, init?: RequestInit) => {
      const url = typeof input === "string" ? input : input.toString()
      if (url.includes("/surface/") && url.includes("/reply")) {
        replyUrl = url
        void init
        return new Response(JSON.stringify(true), { status: 200, headers: { "Content-Type": "application/json" } })
      }
      return new Response("no", { status: 404 })
    }

    const el = stubContainer({ "data-a2ui-id": "surf-pref" })
    const processor = { processMessages: (_msgs: unknown[]) => {} }
    const cb = A2uiRender.createActionCallback(el, processor)
    cb({ actionDesc: "确认" }, { code: 20000, data: {} })

    await new Promise((r) => setTimeout(r, 30))
    expect(replyUrl).toBe("/agentrt/surface/ses_req_pref/reply?directory=%2Fwork%2Fproj")

    w.window.__a2ui_surface_store = prevStore
    A2uiHttpConfig.prefix = prevPrefix
    A2uiHttpConfig.getDirectory = prevDir
    globalThis.fetch = originalFetch
  })

  test("on success (code==20000): calls processor.clearSurfaces(surfaceId) after reply resolves", async () => {
    const w = globalThis as any
    if (typeof w.window === "undefined") w.window = globalThis

    const originalFetch = globalThis.fetch
    const prevStore = w.window.__a2ui_surface_store
    w.window.__a2ui_surface_store = {
      default: [{ id: "ses_req_ok", surfaceId: "surf-ok" }],
    }

    globalThis.fetch = async (input: string | URL | Request) => {
      const url = typeof input === "string" ? input : input.toString()
      if (url.includes("/surface/") && url.includes("/reply")) {
        return new Response(JSON.stringify(true), { status: 200, headers: { "Content-Type": "application/json" } })
      }
      return new Response("no", { status: 404 })
    }

    const el = stubContainer({ "data-a2ui-id": "surf-ok" })
    const clearCalls: string[] = []
    const processor = {
      processMessages: (_msgs: unknown[]) => {},
      clearSurfaces: (id?: string) => {
        clearCalls.push(id ?? "<all>")
      },
    }
    const cb = A2uiRender.createActionCallback(el, processor)
    cb({ actionDesc: "提交" }, { code: 20000, data: {} })

    await new Promise((r) => setTimeout(r, 30))
    expect(clearCalls).toEqual(["surf-ok"])

    w.window.__a2ui_surface_store = prevStore
    globalThis.fetch = originalFetch
  })

  test("on business failure (code!=20000): does NOT call clearSurfaces", async () => {
    const w = globalThis as any
    if (typeof w.window === "undefined") w.window = globalThis

    const originalFetch = globalThis.fetch
    const prevStore = w.window.__a2ui_surface_store
    w.window.__a2ui_surface_store = {
      default: [{ id: "ses_req_bizfail", surfaceId: "surf-bizfail" }],
    }

    globalThis.fetch = async (input: string | URL | Request) => {
      const url = typeof input === "string" ? input : input.toString()
      if (url.includes("/surface/") && url.includes("/reply")) {
        return new Response(JSON.stringify(true), { status: 200, headers: { "Content-Type": "application/json" } })
      }
      return new Response("no", { status: 404 })
    }

    const el = stubContainer({ "data-a2ui-id": "surf-bizfail" })
    const clearCalls: string[] = []
    const processor = {
      processMessages: (_msgs: unknown[]) => {},
      clearSurfaces: (id?: string) => {
        clearCalls.push(id ?? "<all>")
      },
    }
    const cb = A2uiRender.createActionCallback(el, processor)
    cb({ actionDesc: "尝试" }, { code: 40001, message: "nope" })

    await new Promise((r) => setTimeout(r, 30))
    expect(clearCalls).toEqual([])

    w.window.__a2ui_surface_store = prevStore
    globalThis.fetch = originalFetch
  })

  test("on HTTP reply failure: does NOT call clearSurfaces even when isSuccess", async () => {
    const w = globalThis as any
    if (typeof w.window === "undefined") w.window = globalThis

    const originalFetch = globalThis.fetch
    const prevStore = w.window.__a2ui_surface_store
    w.window.__a2ui_surface_store = {
      default: [{ id: "ses_req_httpfail", surfaceId: "surf-httpfail" }],
    }

    globalThis.fetch = async (input: string | URL | Request) => {
      const url = typeof input === "string" ? input : input.toString()
      if (url.includes("/surface/") && url.includes("/reply")) {
        return new Response("boom", { status: 500 })
      }
      return new Response("no", { status: 404 })
    }

    const el = stubContainer({ "data-a2ui-id": "surf-httpfail" })
    const clearCalls: string[] = []
    const processor = {
      processMessages: (_msgs: unknown[]) => {},
      clearSurfaces: (id?: string) => {
        clearCalls.push(id ?? "<all>")
      },
    }
    const cb = A2uiRender.createActionCallback(el, processor)
    cb({ actionDesc: "提交" }, { code: 20000, data: {} })

    await new Promise((r) => setTimeout(r, 30))
    expect(clearCalls).toEqual([])

    w.window.__a2ui_surface_store = prevStore
    globalThis.fetch = originalFetch
  })
})
