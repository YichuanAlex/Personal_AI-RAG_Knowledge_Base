<template>
  <span class="highlighted-text">
    <span
      v-for="(s, i) in segments"
      :key="i"
      :class="s.type === 'skill' ? 'user-message-skill-chip' : undefined"
      :data-highlight="s.type === 'group-member' ? 'group-member' : s.type || undefined"
    >{{ s.text }}</span>
  </span>
</template>

<script setup lang="ts">
import { computed } from "vue"
import type { FilePart, AgentPart } from "../shared/sdk"
import { splitSkillMessageTokens, normalizeSkillMessageForDisplay } from "../prompt/skillMessageDisplay"

type Seg = { text: string; type?: "file" | "query" | "agent" | "patient" | "skill" | "group-member" }

/** 用户消息中的 @群组成员（与 composer chip 序列化结果一致）。
 *  排除 `@/` 开头：工作区文件 mention 现为 `@/绝对路径`，不应被误识别为群组成员。 */
const GROUP_MEMBER_AT_RE = /(^|\s)(@[^\s@/]+)/g

/** 提交态纯文本里的患者占位（与 chip 序列化结果一致），在气泡中与 @文件/@agent 同类高亮 */
const PATIENT_RE = /@patient:\d+/g

function splitGroupMemberMentionTokens(segs: Seg[]): Seg[] {
  return segs.flatMap((seg) => {
    if (seg.type) return [seg]
    const t = seg.text
    const parts: Seg[] = []
    let last = 0
    GROUP_MEMBER_AT_RE.lastIndex = 0
    for (const m of t.matchAll(GROUP_MEMBER_AT_RE)) {
      const mi = m.index ?? 0
      const lead = m[1] ?? ""
      const mention = m[2] ?? ""
      if (mention.startsWith("@patient:")) continue
      const mentionStart = mi + lead.length
      if (mi > last) parts.push({ text: t.slice(last, mi) })
      if (lead && lead !== " ") parts.push({ text: lead })
      parts.push({ text: mention, type: "group-member" })
      last = mentionStart + mention.length
    }
    if (last < t.length) parts.push({ text: t.slice(last) })
    return parts.length ? parts : [{ text: t }]
  })
}

function splitPatientTokens(segs: Seg[]): Seg[] {
  return segs.flatMap((seg) => {
    if (seg.type) return [seg]
    const t = seg.text
    const parts: Seg[] = []
    let last = 0
    PATIENT_RE.lastIndex = 0
    for (const m of t.matchAll(PATIENT_RE)) {
      const mi = m.index ?? 0
      if (mi > last) parts.push({ text: t.slice(last, mi) })
      parts.push({ text: m[0], type: "patient" })
      last = mi + m[0].length
    }
    if (last < t.length) parts.push({ text: t.slice(last) })
    return parts.length ? parts : [{ text: t }]
  })
}

const props = defineProps<{
  text: string
  references: FilePart[]
  agents: AgentPart[]
}>()

const segments = computed((): Seg[] => {
  const t = normalizeSkillMessageForDisplay(props.text)
  const allRefs: { start: number; end: number; type: "file" | "query" | "agent" }[] = [
    ...props.references
      .filter((r) => r.source?.text?.start !== undefined && r.source?.text?.end !== undefined)
      .map((r) => {
        const src = r.source as { path?: unknown } | undefined
        const isQuery = typeof src?.path === "string" && (src.path as string).startsWith("query:")
        return {
          start: r.source!.text!.start,
          end: r.source!.text!.end,
          type: (isQuery ? "query" : "file") as "file" | "query",
        }
      }),
    ...props.agents
      .filter((a) => a.source?.start !== undefined && a.source?.end !== undefined)
      .map((a) => ({ start: a.source!.start, end: a.source!.end, type: "agent" as const })),
  ].sort((a, b) => a.start - b.start)
  if (t.includes("@/Users")) {
    console.log("[HighlightedTextView] text=", t.slice(0, 80), "refs=", props.references.length, "allRefs=", allRefs.length, "agents=", props.agents.length)
    ;(window as unknown as { __htv?: unknown }).__htv = { text: t, refs: props.references, allRefs }
  }

  const result: Seg[] = []
  let last = 0
  for (const ref of allRefs) {
    if (ref.start < last) continue
    if (ref.start > last) result.push({ text: t.slice(last, ref.start) })
    result.push({ text: t.slice(ref.start, ref.end), type: ref.type })
    last = ref.end
  }
  if (last < t.length) result.push({ text: t.slice(last) })
  return splitSkillMessageTokens(splitGroupMemberMentionTokens(splitPatientTokens(result)))
})
</script>
