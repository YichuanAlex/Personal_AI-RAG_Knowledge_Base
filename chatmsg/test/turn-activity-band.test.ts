import { describe, expect, test } from "vitest"

import {
  buildActivityBandStatSegments,
  buildActivityBandSummaryItems,
  buildTimelineDisplayEntries,
  buildProcessFlatDisplayEntries,
  computeReasoningRoundBandRanges,
  isActivityBandMember,
  isActivityBandBusy,
  isActivityBandStructuralBoundary,
  mergeStandaloneFileToolsIntoDisplayEntries,
  mergeAdjacentActivityBands,
} from "../src/sesturn/turnActivityBand"
import type { TimelineGroupEntry } from "../src/sesturn/TimelineGroupEntriesView"
import type { AssistantMessage, Part as PartType, ToolPart } from "../src/shared/sdk/client"

describe("turnActivityBand", () => {
  const msg = { id: "m1", sessionID: "s1", role: "assistant", time: { created: 1000 } } as AssistantMessage
  const t = (key: string, params?: Record<string, string | number>) => {
    if (key === "ui.sessionTurn.mcpGroup.calledServer") {
      return `调用 ${params?.server} ${params?.count} 次`
    }
    if (key === "ui.sessionTurn.contextGroup.separator") return " · "
    return key
  }

  const reasoning = (id: string): TimelineGroupEntry => ({
    kind: "part",
    key: `part:m1:${id}`,
    messageID: msg.id,
    message: msg,
    part: { type: "reasoning", id, text: "思考" } as PartType,
  })

  const transition = (text: string): TimelineGroupEntry => ({
    kind: "part",
    key: `part:m1:tx-${text.slice(0, 4)}`,
    messageID: msg.id,
    message: msg,
    part: { type: "text", id: "tx", text } as PartType,
    textSegment: "transition",
  })

  const mcpGroup = (server: string, count: number): TimelineGroupEntry => ({
    kind: "mcp",
    key: `mcp:${server}:t1`,
    server,
    parts: Array.from({ length: count }, (_, i) => ({
      messageID: msg.id,
      message: msg,
      part: { type: "tool", id: `${server}-${i}`, tool: "mcp_call" } as ToolPart,
    })),
  })

  const skillTool = (id: string, status = "completed"): TimelineGroupEntry => ({
    kind: "part",
    key: `part:m1:${id}`,
    messageID: msg.id,
    message: msg,
    part: {
      type: "tool",
      id,
      tool: "skill",
      state: { status },
    } as ToolPart,
  })

  const editTool = (id: string, file = "pptx_config.json"): TimelineGroupEntry => ({
    kind: "part",
    key: `part:m1:${id}`,
    messageID: msg.id,
    message: msg,
    part: {
      type: "tool",
      id,
      tool: "edit",
      state: {
        status: "completed",
        metadata: { filediff: { file: `/proj/${file}`, before: "", after: "{}" } },
      },
    } as ToolPart,
  })

  const alwaysVisible = () => true
  const hideTransition = (g: TimelineGroupEntry) =>
    !(g.kind === "part" && g.part.type === "text" && g.textSegment === "transition")

  test("isActivityBandMember includes mcp groups, not reasoning", () => {
    expect(isActivityBandMember(mcpGroup("rest", 1))).toBe(true)
    expect(isActivityBandMember(reasoning("r1"))).toBe(false)
  })

  test("computeReasoningRoundBandRanges merges different MCP servers in same round", () => {
    const groups: TimelineGroupEntry[] = [
      reasoning("r1"),
      mcpGroup("rest", 4),
      mcpGroup("get", 1),
      reasoning("r2"),
    ]

    const ranges = computeReasoningRoundBandRanges(groups)

    expect(ranges).toHaveLength(1)
    expect(ranges[0].groups.map((g) => (g.kind === "mcp" ? g.server : g.key))).toEqual(["rest", "get"])
  })

  test("buildTimelineDisplayEntries places merged band after reasoning in order", () => {
    const groups: TimelineGroupEntry[] = [
      reasoning("r1"),
      mcpGroup("rest", 4),
      mcpGroup("get", 1),
      reasoning("r2"),
    ]

    const entries = buildTimelineDisplayEntries(groups, alwaysVisible)

    expect(entries.map((e) => e.kind)).toEqual(["group", "activity-band", "group"])
    if (entries[1].kind === "activity-band") {
      expect(entries[1].groups).toHaveLength(2)
    }
  })

  test("buildActivityBandStatSegments keeps per-server MCP labels", () => {
    const segments = buildActivityBandStatSegments([mcpGroup("rest", 4), mcpGroup("get", 1)], t)
    expect(segments).toEqual(["调用 rest 4 次", "调用 get 1 次"])
  })

  test("buildActivityBandSummaryItems includes icon per segment", () => {
    const items = buildActivityBandSummaryItems([mcpGroup("rest", 4), mcpGroup("get", 1)], t)
    expect(items).toEqual([
      { icon: "mcp", text: "调用 rest 4 次" },
      { icon: "mcp", text: "调用 get 1 次" },
    ])
  })

  test("buildActivityBandSummaryItems uses filename for edit tools", () => {
    const items = buildActivityBandSummaryItems(
      [editTool("e1"), mcpGroup("rest", 1)],
      (key, params) => {
        if (key === "ui.sessionTurn.activityBand.editFile") return `编辑 ${params?.file}`
        if (key === "ui.sessionTurn.mcpGroup.calledServer") {
          return `调用 ${params?.server} ${params?.count} 次`
        }
        return key
      },
    )
    expect(items).toEqual([
      { icon: "code-lines", text: "编辑 pptx_config.json" },
      { icon: "mcp", text: "调用 rest 1 次" },
    ])
  })

  test("mergeStandaloneFileToolsIntoDisplayEntries merges orphan edit into following band", () => {
    const entries = mergeStandaloneFileToolsIntoDisplayEntries([
      { kind: "group", group: editTool("e1") },
      { kind: "activity-band", key: "band:rest", groups: [mcpGroup("rest", 1)] },
    ])

    expect(entries).toHaveLength(1)
    expect(entries[0].kind).toBe("activity-band")
    if (entries[0].kind === "activity-band") {
      expect(entries[0].groups).toHaveLength(2)
    }
  })

  test("mergeAdjacentActivityBands merges consecutive activity bands", () => {
    const merged = mergeAdjacentActivityBands([
      { kind: "activity-band", key: "band:edit", groups: [editTool("e1")] },
      { kind: "activity-band", key: "band:rest", groups: [mcpGroup("rest", 1)] },
    ])

    expect(merged).toHaveLength(1)
    expect(merged[0].kind).toBe("activity-band")
    if (merged[0].kind === "activity-band") {
      expect(merged[0].groups).toHaveLength(2)
    }
  })

  test("buildTimelineDisplayEntries merges edit-only band with following tool band", () => {
    const groups: TimelineGroupEntry[] = [
      reasoning("r1"),
      editTool("e1"),
      mcpGroup("rest", 1),
    ]

    const entries = buildTimelineDisplayEntries(groups, alwaysVisible)

    expect(entries.map((e) => e.kind)).toEqual(["group", "activity-band"])
    if (entries[1].kind === "activity-band") {
      expect(entries[1].groups.map((g) => g.key)).toEqual([editTool("e1").key, mcpGroup("rest", 1).key])
    }
  })

  test("buildTimelineDisplayEntries merges standalone failed edit with next activity band", () => {
    const failedEdit = (id: string, file = "pptx_config.json"): TimelineGroupEntry => ({
      kind: "part",
      key: `part:m1:${id}`,
      messageID: msg.id,
      message: msg,
      part: {
        type: "tool",
        id,
        tool: "edit",
        state: {
          status: "completed",
          output: JSON.stringify({ error: "write failed" }),
          metadata: { filediff: { file: `/proj/${file}`, before: "", after: "{}" } },
        },
      } as ToolPart,
    })

    const groups: TimelineGroupEntry[] = [
      reasoning("r1"),
      failedEdit("e1"),
      mcpGroup("rest", 1),
    ]

    const entries = buildTimelineDisplayEntries(groups, alwaysVisible)

    expect(entries.map((e) => e.kind)).toEqual(["group", "activity-band"])
    if (entries[1].kind === "activity-band") {
      expect(entries[1].groups.map((g) => g.key)).toEqual([failedEdit("e1").key, mcpGroup("rest", 1).key])
    }
  })

  test("splits tool bands across reasoning rounds", () => {
    const groups: TimelineGroupEntry[] = [
      reasoning("r1"),
      mcpGroup("rest", 4),
      reasoning("r2"),
      mcpGroup("get", 1),
    ]

    const entries = buildTimelineDisplayEntries(groups, alwaysVisible)

    expect(entries.map((e) => e.kind)).toEqual(["group", "activity-band", "group", "activity-band"])
  })

  test("transition dialogue splits bands and keeps order when visible", () => {
    const dialogue = transition("我先说明当前情况，再继续查数据。")
    const groups: TimelineGroupEntry[] = [
      reasoning("r1"),
      mcpGroup("rest", 4),
      dialogue,
      mcpGroup("get", 1),
    ]

    const ranges = computeReasoningRoundBandRanges(groups)

    expect(ranges).toHaveLength(2)
    expect(isActivityBandStructuralBoundary(dialogue)).toBe(true)

    const entries = buildTimelineDisplayEntries(groups, alwaysVisible)
    expect(entries.map((e) => e.kind)).toEqual(["group", "activity-band", "group", "activity-band"])
  })

  test("transition dialogue splits bands structurally even when hidden while working", () => {
    const dialogue = transition("中间自然对话")
    const groups: TimelineGroupEntry[] = [
      reasoning("r1"),
      mcpGroup("rest", 4),
      dialogue,
      mcpGroup("get", 1),
    ]

    const ranges = computeReasoningRoundBandRanges(groups)
    expect(ranges).toHaveLength(2)

    const entries = buildTimelineDisplayEntries(groups, hideTransition)
    expect(entries.map((e) => e.kind)).toEqual(["group", "activity-band", "activity-band"])
  })

  test("isActivityBandBusy when a tool is still running", () => {
    const bandGroups: TimelineGroupEntry[] = [skillTool("t1", "running")]

    expect(
      isActivityBandBusy(bandGroups, {
        working: true,
        isGroupBusy: () => false,
        isGroupAllTerminal: () => true,
      }),
    ).toBe(true)
  })

  test("isActivityBandBusy is false when session stopped but tool part still running", () => {
    const bandGroups: TimelineGroupEntry[] = [mcpGroup("rest", 1)]

    bandGroups[0].parts[0].part = {
      type: "tool",
      id: "rest-0",
      tool: "mcp_call",
      state: { status: "running" },
    } as ToolPart

    expect(
      isActivityBandBusy(bandGroups, {
        working: false,
        isGroupBusy: (parts) =>
          parts.some((p) => (p.part as ToolPart).state?.status === "running"),
        isGroupAllTerminal: () => false,
      }),
    ).toBe(false)
  })

  test("isActivityBandBusy is false when all tools completed and session idle", () => {
    expect(
      isActivityBandBusy([mcpGroup("rest", 1)], {
        working: false,
        isGroupBusy: () => false,
        isGroupAllTerminal: () => true,
      }),
    ).toBe(false)
  })

  test("buildProcessFlatDisplayEntries keeps reasoning and tool groups as separate rows", () => {
    const contextGroup = (): TimelineGroupEntry => ({
      kind: "context",
      key: "context:t1",
      parts: [
        {
          messageID: msg.id,
          message: msg,
          part: { type: "tool", id: "t1", tool: "read" } as ToolPart,
        },
      ],
    })

    const groups: TimelineGroupEntry[] = [reasoning("r1"), contextGroup(), reasoning("r2"), mcpGroup("rest", 2)]

    const entries = buildProcessFlatDisplayEntries(groups, alwaysVisible)

    expect(entries.map((e) => e.kind)).toEqual(["group", "group", "group", "group"])
    expect(entries.map((e) => (e.kind === "group" ? e.group.kind : e.kind))).toEqual([
      "part",
      "context",
      "part",
      "mcp",
    ])
  })
})
