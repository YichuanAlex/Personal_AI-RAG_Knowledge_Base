<template>
  <BasicTool
    icon="mcp"
    :hide-details="hideDetails"
    :force-open="forceOpen"
    :locked="locked"
    :default-open="defaultOpen"
    :trigger-shimmer="triggerShimmer"
    :error-message="props.errorMessage"
    :status="props.status"
    :output="props.output"
    :duration-seconds="props.durationSeconds"
    :trigger="{
      title: displayTitle,
      subtitle: subtitle,
      args: args,
    }"
  />
</template>

<script setup lang="ts">
import { computed } from "vue"
import { useI18n } from "../../../widget/context"
import BasicTool from "./BasicTool.vue"

const props = withDefaults(
  defineProps<{
    tool: string
    input?: Record<string, any>
    metadata?: Record<string, any>
    /** 与 ToolPartDisplay 注入一致：running / completed / error */
    status?: string
    errorMessage?: string
    output?: string
    hideDetails?: boolean
    forceOpen?: boolean
    locked?: boolean
    defaultOpen?: boolean
    durationSeconds?: number
  }>(),
  {
    input: () => ({}),
    metadata: () => ({}),
    hideDetails: false,
    forceOpen: false,
    locked: false,
    defaultOpen: false,
  },
)

const triggerShimmer = computed(
  () => props.status === "running" || props.status === "pending",
)

const { t } = useI18n()

/** 与 PartToolInfo / ZhDictionary 对齐；未注册专用组件时的标题 */
const TOOL_TITLE_I18N_KEY: Record<string, string> = {
  read: "ui.tool.read",
  list: "ui.tool.list",
  glob: "ui.tool.glob",
  grep: "ui.tool.grep",
  bash: "ui.tool.shell",
  edit: "ui.tool.edit",
  write: "ui.tool.write",
  write_begin: "ui.tool.writeBegin",
  write_content: "ui.tool.writeContent",
  multiedit: "ui.tool.multiedit",
  apply_patch: "ui.tool.patch",
  patch: "ui.tool.patch",
  webfetch: "ui.tool.webfetch",
  websearch: "ui.tool.websearch",
  code_search: "ui.tool.codesearch",
  memory_get: "ui.tool.memoryGet",
  memory_append: "ui.tool.memoryAppend",
  memory_write: "ui.tool.memoryWrite",
  memory_search: "ui.tool.memorySearch",
  memory_list: "ui.tool.memoryList",
  batch: "ui.tool.batch",
  mcp_status: "ui.tool.mcpStatus",
  todo_add: "ui.tool.todos",
  todo_get: "ui.tool.todos.read",
  plan_enter: "ui.tool.planEnter",
  plan_exit: "ui.tool.planExit",
  skill: "ui.tool.skill",
  lsp: "ui.tool.lsp",
  db_query: "ui.tool.dbQuery",
  db_status: "ui.tool.dbStatus",
  db_schema: "ui.tool.dbSchema",
  db_help: "ui.tool.dbHelp",
  ask_question: "ui.tool.askQuestion",
  question: "ui.tool.askQuestion",
  await_surface: "ui.tool.awaitSurface",
  display_surface: "ui.tool.displaySurface",
  invalid: "ui.tool.invalid",
}

const TOOL_TITLE_FALLBACK: Record<string, string> = {}

/** 工具名 → subtitle 优先提取 key 列表（优先级从高到低） */
const TOOL_SUBTITLE_KEYS: Record<string, string[]> = {
  websearch: ["query"],
  code_search: ["query"],
  db_query: ["sql"],
  db_status: ["datasource"],
  db_schema: ["action", "query", "domain"],
  db_help: ["table", "domain"],
  skill: ["name"],
  lsp: ["operation", "filePath"],
  batch: ["tool_calls"],
  memory_search: ["query"],
  memory_get: ["path", "directory"],
  memory_write: ["path", "directory"],
  memory_append: ["path", "directory"],
  patch: ["path", "filePath"],
  plan_enter: [],
  plan_exit: [],
}

/** 默认 subtitle 优先提取 key 列表 */
const DEFAULT_SUBTITLE_KEYS = [
  "query",
  "keyword",
  "name",
  "sql",
  "command",
  "metric",
  "table",
  "rule",
  "description",
  "search",
  "pattern",
  "path",
  "url",
  "id",
  "type",
]

const displayTitle = computed(() => {
  const i18nKey = TOOL_TITLE_I18N_KEY[props.tool]
  if (i18nKey) {
    const label = t(i18nKey)
    if (label !== i18nKey) return label
  }
  return TOOL_TITLE_FALLBACK[props.tool] ?? props.tool
})

function getSubtitleKeys(tool: string): string[] {
  return TOOL_SUBTITLE_KEYS[tool] ?? DEFAULT_SUBTITLE_KEYS
}

function truncate(s: string, max: number): string {
  return s.length > max ? s.slice(0, max) + "…" : s
}

function extractSkillSubtitle(
  input: Record<string, any> | undefined,
  metadata: Record<string, any> | undefined,
): string | undefined {
  const name = typeof input?.name === "string" && input.name.length > 0 ? input.name : undefined
  const dir =
    (typeof metadata?.dir === "string" && metadata.dir.length > 0 ? metadata.dir : undefined) ??
    (typeof metadata?.path === "string" && metadata.path.length > 0 ? metadata.path : undefined) ??
    (typeof input?.dir === "string" && input.dir.length > 0 ? input.dir : undefined) ??
    (typeof input?.path === "string" && input.path.length > 0 ? input.path : undefined)

  if (name && dir) return `${truncate(name, 48)} · ${truncate(dir, 80)}`
  return name ?? dir
}

function extractSubtitle(
  input: Record<string, any> | undefined,
  tool: string,
  metadata: Record<string, any> | undefined,
): string | undefined {
  if (tool === "skill") return extractSkillSubtitle(input, metadata)
  if (!input) return undefined
  const keys = getSubtitleKeys(tool)
  for (const key of keys) {
    const val = input[key]
    if (typeof val === "string" && val.length > 0) return truncate(val, 80)
    if (Array.isArray(val) && val.length > 0) {
      // 数组类字段显示数量
      return `${val.length} 项`
    }
  }
  const entries = Object.entries(input).filter(
    ([, v]) => (typeof v === "string" && v.length > 0) || typeof v === "number",
  )
  if (entries.length === 0) return undefined
  const [, first] = entries[0]
  const s = String(first)
  return truncate(s, 80)
}

function extractArgs(
  input: Record<string, any> | undefined,
  subtitleValue: string | undefined,
  tool: string,
): string[] {
  if (!input) return []
  const args: string[] = []
  for (const [k, v] of Object.entries(input)) {
    if (tool === "skill" && k === "name") continue
    if (typeof v !== "string" && typeof v !== "number") continue
    const s = String(v)
    if (!s || s === subtitleValue) continue
    const display = truncate(s, 50)
    args.push(`${k}=${display}`)
    if (args.length >= 3) break
  }
  return args
}

const subtitle = computed(() => extractSubtitle(props.input, props.tool, props.metadata))
const args = computed(() => extractArgs(props.input, subtitle.value, props.tool))
</script>
