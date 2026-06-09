import { afterEach, beforeEach, describe, expect, test } from "bun:test"
import { A2uiHttpConfig, buildA2uiBackendUrl } from "../src/shared/a2ui/A2uiHttpConfig"

type GetDirFn = null | (() => string | null | undefined)

type GetAgentFn = null | (() => string | null | undefined)

describe("A2uiHttpConfig.buildA2uiBackendUrl", () => {
  let savedPrefix: string
  let savedDir: GetDirFn
  let savedAgent: GetAgentFn

  beforeEach(() => {
    savedPrefix = A2uiHttpConfig.prefix
    savedDir = A2uiHttpConfig.getDirectory
    savedAgent = A2uiHttpConfig.getAgent
  })

  afterEach(() => {
    A2uiHttpConfig.prefix = savedPrefix
    A2uiHttpConfig.getDirectory = savedDir
    A2uiHttpConfig.getAgent = savedAgent
  })

  test("默认无前缀、无 directory 时保持原 path", () => {
    A2uiHttpConfig.prefix = ""
    A2uiHttpConfig.getDirectory = null
    expect(buildA2uiBackendUrl("/surface/abc/reply")).toBe("/surface/abc/reply")
  })

  test("注入 prefix 后路径前置生效", () => {
    A2uiHttpConfig.prefix = "/agentrt"
    A2uiHttpConfig.getDirectory = null
    expect(buildA2uiBackendUrl("/surface/abc/reply")).toBe("/agentrt/surface/abc/reply")
  })

  test("注入 directory 后追加 ?directory=...", () => {
    A2uiHttpConfig.prefix = ""
    A2uiHttpConfig.getDirectory = () => "/work/proj"
    expect(buildA2uiBackendUrl("/surface/abc/reply")).toBe(
      "/surface/abc/reply?directory=%2Fwork%2Fproj",
    )
  })

  test("prefix + directory 同时生效", () => {
    A2uiHttpConfig.prefix = "/agentrt"
    A2uiHttpConfig.getDirectory = () => "/work/proj"
    expect(buildA2uiBackendUrl("/surface/abc/reply")).toBe(
      "/agentrt/surface/abc/reply?directory=%2Fwork%2Fproj",
    )
  })

  test("path 自带 query 时 directory 用 & 拼接", () => {
    A2uiHttpConfig.prefix = ""
    A2uiHttpConfig.getDirectory = () => "/p"
    const url = buildA2uiBackendUrl("/a2ui-template/foo?ctx=1")
    expect(url).toBe("/a2ui-template/foo?ctx=1&directory=%2Fp")
  })

  test("getDirectory 返回 null/空字符串时不附加 directory", () => {
    A2uiHttpConfig.prefix = "/agentrt"
    A2uiHttpConfig.getDirectory = () => null
    expect(buildA2uiBackendUrl("/surface/x/reply")).toBe("/agentrt/surface/x/reply")

    A2uiHttpConfig.getDirectory = () => ""
    expect(buildA2uiBackendUrl("/surface/x/reply")).toBe("/agentrt/surface/x/reply")
  })

  test("extra 参数与 directory 合并写入 query", () => {
    A2uiHttpConfig.prefix = ""
    A2uiHttpConfig.getDirectory = () => "/p"
    const url = buildA2uiBackendUrl("/x", { foo: "bar" })
    expect(url.startsWith("/x?")).toBe(true)
    const u = new URL(url, "http://localhost")
    expect(u.searchParams.get("directory")).toBe("/p")
    expect(u.searchParams.get("foo")).toBe("bar")
  })

  test("extra.agent 优先于 getAgent 注入", () => {
    A2uiHttpConfig.getAgent = () => "mdtms"
    const url = buildA2uiBackendUrl("/a2ui-template/foo", { agent: "build" })
    const u = new URL(url, "http://localhost")
    expect(u.searchParams.get("agent")).toBe("build")
  })
})
