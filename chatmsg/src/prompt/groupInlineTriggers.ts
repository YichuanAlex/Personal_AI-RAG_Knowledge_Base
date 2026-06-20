import type { InlineTriggerSpec } from "./inline-trigger.types"
import {
  buildCloseRouting,
  buildContinueRouting,
  buildDiscussRouting,
} from "../session/groupRouting"

/** 群组 bound 时注册的 slash / @ 触发器（v0.6 P2） */
export function createGroupInlineTriggers(groupBound: boolean): InlineTriggerSpec[] {
  if (!groupBound) return []
  return [
    {
      prefix: "/讨论",
      id: "group-discuss",
      label: "/讨论",
      description: "显式发起多席会商（总管开题）",
      paletteOrder: 0,
      interceptEnter: true,
      onTrigger: (ctx) => {
        const topic = ctx.query.trim()
        if (!topic) return false
        return {
          submitPrompt: topic,
          groupRouting: buildDiscussRouting(),
          shortcutClickEcho: {
            label: "讨论",
            action: "group-discuss",
            prompt: topic,
          },
        }
      },
    },
    {
      prefix: "/续议",
      id: "group-continue",
      label: "/续议",
      description: "续议插话（总管结合近期发言再 relay）",
      paletteOrder: 1,
      interceptEnter: true,
      onTrigger: (ctx) => {
        const note = ctx.query.trim()
        const submitPrompt = note || "请结合近期讨论继续推进。"
        return {
          submitPrompt,
          groupRouting: buildContinueRouting(),
          shortcutClickEcho: {
            label: "续议",
            action: "group-continue",
            prompt: submitPrompt,
          },
        }
      },
    },
    {
      prefix: "/结束",
      id: "group-close",
      label: "/结束",
      description: "请求总管收尾并暂停主持器",
      paletteOrder: 2,
      interceptEnter: true,
      onTrigger: (ctx) => {
        const note = ctx.query.trim()
        const submitPrompt = note || "请结束本次会商并汇总。"
        return {
          submitPrompt,
          groupRouting: buildCloseRouting(),
          shortcutClickEcho: {
            label: "结束",
            action: "group-close",
            prompt: submitPrompt,
          },
        }
      },
    },
    {
      prefix: "@",
      id: "group-member-mention",
      label: "@ 成员",
      description: "点名群组成员（direct 单席问答）",
      paletteOrder: 3,
      interceptEnter: true,
      onTrigger: () => {
        /* void → 打开 GroupMemberMentionPopup */
      },
    },
  ]
}
