import { describe, expect, test } from "vitest"

import {
  buildMcpCallArgSummary,
  buildMcpCallDetailMarkdown,
  buildMcpCallExpandMarkdown,
  formatJsonForPanel,
  parseMcpCallArguments,
  resolveServerFromToolKey,
  shortToolNameFromKey,
} from "../src/msgpart/tools/context/mcpCallDisplay"

describe("mcpCallDisplay", () => {
  test("shortToolNameFromKey strips known server prefix", () => {
    expect(shortToolNameFromKey("mdt_clinical_ontology_infer_admission")).toBe(
      "ontology_infer_admission",
    )
    expect(shortToolNameFromKey("tushare_mcp_ths_hot")).toBe("ths_hot")
  })

  test("resolveServerFromToolKey resolves hyphenated server", () => {
    expect(resolveServerFromToolKey("mdt_clinical_ontology_infer_admission")).toBe("mdt-clinical")
    expect(resolveServerFromToolKey("tushare_mcp_ths_hot")).toBe("tushare-mcp")
  })

  test("parseMcpCallArguments handles JSON string and object", () => {
    const json =
      '{"diseaseType":"SCLC","facts":{"ComplexityFact":{"brainMetastasis":false}}}'
    const parsed = parseMcpCallArguments(json)
    expect(parsed?.diseaseType).toBe("SCLC")
    expect(parseMcpCallArguments({ diseaseType: "NSCLC" })?.diseaseType).toBe("NSCLC")
    expect(parseMcpCallArguments("{ incomplete")).toBeNull()
  })

  test("buildMcpCallArgSummary prefers key fields and summarizes nested objects", () => {
    const args = {
      diseaseType: "SCLC",
      facts: { ComplexityFact: { a: 1 }, StageFact: { b: 2 } },
    }
    expect(buildMcpCallArgSummary(args)).toContain("diseaseType=SCLC")
    expect(buildMcpCallArgSummary(args)).toContain("facts: 2 项")
    expect(buildMcpCallArgSummary(null, '{"onlyRaw":true}')).toContain("onlyRaw")
  })

  test("buildMcpCallDetailMarkdown includes arguments and output sections", () => {
    const md = buildMcpCallDetailMarkdown(
      { diseaseType: "SCLC" },
      '{"diseaseType":"SCLC"}',
      '{"eligibilityStatusZh":"推理失败"}',
    )
    expect(md).toContain("**参数**")
    expect(md).toContain("**结果**")
    expect(md).toContain("SCLC")
    expect(md).toContain("推理失败")
  })

  test("buildMcpCallExpandMarkdown includes summary block like hover tip", () => {
    const md = buildMcpCallExpandMarkdown(
      "mdt_clinical_consultation_application_get_by_id",
      "mdt-clinical",
      { applicationId: 135 },
      '{"applicationId":135}',
      '{"ok":true}',
    )
    expect(md).toContain("**调用摘要**")
    expect(md).toContain("tool_key: mdt_clinical_consultation_application_get_by_id")
    expect(md).toContain("server: mdt-clinical")
    expect(md).toContain("applicationId=135")
    expect(md).toContain("**结果**")
  })

  test("formatJsonForPanel pretty-prints JSON strings", () => {
    const out = formatJsonForPanel('{"applicationId":"135"}')
    expect(out).toContain('"applicationId"')
    expect(out).toContain("135")
  })
})
