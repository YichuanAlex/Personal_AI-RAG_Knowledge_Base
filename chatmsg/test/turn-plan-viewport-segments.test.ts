import { describe, expect, test } from "vitest"
import type { AssistantMessage, ToolPart } from "../src/shared/sdk/client"
import type { SessionDataStore } from "../src/session/SessionDataContext"
import { isPlanTodowritePart, shouldShowTodosToolInTimeline } from "../src/session/sessionTodoUiState"
import { resolveAssistantMessagesForUserTurn } from "../src/sesturn/turnAssistantMessages"
import { buildViewportTimelineSegments } from "../src/sesturn/turnViewportSegments"
import type { TimelineGroupEntry } from "../src/sesturn/TimelineGroupEntriesView"

const SID = "ses_plan_test"
const USER = "msg_user"
const BUILD = "msg_build"
const PLAN_SYN = "msg_plan_syn"
const PLAN = "msg_plan"

function assistant(id: string, parentID: string, agent?: string): AssistantMessage {
  return {
    id,
    sessionID: SID,
    role: "assistant",
    parentID,
    agent,
    time: { created: 1 },
  } as AssistantMessage
}

function partGroup(
  message: AssistantMessage,
  part: ToolPart | { id: string; type: string; text?: string; metadata?: object },
  extra?: Partial<Extract<TimelineGroupEntry, { kind: "part" }>>,
): TimelineGroupEntry {
  return {
    kind: "part",
    key: `part:${message.id}:${part.id}`,
    messageID: message.id,
    message,
    part: part as ToolPart,
    ...extra,
  }
}

describe("plan_enter viewport segments", () => {
  const buildMsg = assistant(BUILD, USER, "build")
  const planMsg = assistant(PLAN, PLAN_SYN, "plan")

  const groups: TimelineGroupEntry[] = [
    partGroup(buildMsg, { id: "r1", type: "reasoning", text: "think build" }),
    partGroup(buildMsg, {
      id: "t1",
      type: "text",
      text: "好的，先进入规划模式：",
      metadata: { segment: "transition" },
    }),
    partGroup(buildMsg, { id: "pe1", type: "tool", tool: "plan_enter", callID: "c1", state: { status: "completed" } } as ToolPart),
    partGroup(planMsg, { id: "r2", type: "reasoning", text: "think plan" }),
    partGroup(planMsg, {
      id: "t2",
      type: "text",
      text: "我来按要求生成三个 pending 待办，然后退出规划模式。",
      metadata: { segment: "transition" },
    }),
    partGroup(planMsg, {
      id: "todo1",
      type: "tool",
      tool: "todo_add",
      callID: "c2",
      state: {
        status: "running",
        input: {
          todos:
            '[{"content":"用 echo 输出 OK1","priority":"high"},{"content":"用 echo 输出 OK2","priority":"high"}]',
        },
      },
    } as ToolPart),
    partGroup(planMsg, { id: "px1", type: "tool", tool: "plan_exit", callID: "c3", state: { status: "completed" } } as ToolPart),
  ]

  const store = {
    session_status: {},
    message: {
      [SID]: [
        { id: USER, role: "user", sessionID: SID },
        buildMsg,
        { id: PLAN_SYN, role: "user", sessionID: SID, agent: "plan" },
        planMsg,
      ],
    },
    part: {
      [PLAN_SYN]: [
        {
          id: "syn",
          type: "text",
          text: "用户已通过 plan_enter 进入规划模式。",
          synthetic: true,
        },
      ],
    },
  } as unknown as SessionDataStore

  test("resolveAssistantMessages folds plan handoff into real user turn", () => {
    const messages = store.message[SID]!
    const folded = resolveAssistantMessagesForUserTurn(USER, messages, 0, {
      getParts: (id) => store.part[id],
    })
    expect(folded.map((m) => m.id)).toEqual([BUILD, PLAN])
  })

  test("plan todo_add while streaming does not split process viewport", () => {
    const todoPart = groups[5]!.kind === "part" ? (groups[5]!.part as ToolPart) : undefined
    expect(todoPart?.tool).toBe("todo_add")
    expect(shouldShowTodosToolInTimeline(store, SID, PLAN, "todo1", todoPart)).toBe(false)

    const segments = buildViewportTimelineSegments(groups, {
      isResponseGroup: () => false,
      isPendingActionEntry: () => false,
      isDeliverableEntry: () => false,
      isTodoPanelEntry: (g) => {
        if (g.kind !== "part" || g.part.type !== "tool") return false
        if ((g.part as ToolPart).tool !== "todo_add") return false
        if (g.message?.agent === "plan") return false
        return true
      },
      isVisibleTodoEntry: (g) =>
        g.kind === "part" &&
        g.part.type === "tool" &&
        (g.part as ToolPart).tool === "todo_add" &&
        g.message?.agent !== "plan",
    })

    expect(segments.filter((s) => s.kind === "process")).toHaveLength(1)
    expect(segments.some((s) => s.kind === "todos")).toBe(false)
  })

  test("isPlanTodowritePart detects plan agent metadata", () => {
    const tp = {
      tool: "todo_add",
      state: { metadata: { agent: "plan" } },
    } as ToolPart
    expect(isPlanTodowritePart(tp, [{ id: "1", content: "x", status: "pending" }])).toBe(true)
  })
})
