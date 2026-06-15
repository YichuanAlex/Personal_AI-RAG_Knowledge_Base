import { A2UI_ACTION_AGENT_RELY_ANSWER_KEY } from "../types/a2ui"

export type SurfaceAnswerDisplayRow = {
  key: string
  label: string
  value: string
}

export type SurfaceAnswerDisplay = {
  status: "success" | "failure" | "unknown"
  statusLabel: string
  rows: SurfaceAnswerDisplayRow[]
  preview: string
}

function stripBracketWrap(value: string): string {
  const trimmed = value.trim()
  if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
    return trimmed.slice(1, -1).trim()
  }
  return trimmed
}

function normalizeFieldValue(value: string): string {
  return value
    .replace(/\(\.\.\.\(文本\)\)/g, "…")
    .replace(/\(文本\)/g, "")
    .trim()
}

function firstAnswerValue(answers: Record<string, unknown>, key: string): string | undefined {
  const raw = answers[key]
  if (Array.isArray(raw) && raw.length > 0) {
    const s = String(raw[0]).trim()
    return s || undefined
  }
  if (typeof raw === "string") {
    const s = raw.trim()
    return s || undefined
  }
  return undefined
}

function buildFromStructuredAnswers(answers: Record<string, unknown>): SurfaceAnswerDisplay | null {
  const actionDesc = firstAnswerValue(answers, "__actionDesc")
  const successRaw = firstAnswerValue(answers, "__success")
  const message = firstAnswerValue(answers, "__message")
  const hasStructured = Boolean(actionDesc || successRaw || message || firstAnswerValue(answers, "__data"))
  if (!hasStructured) return null

  const success = successRaw === "true"
  const failure = successRaw === "false"
  const rows: SurfaceAnswerDisplayRow[] = []

  if (actionDesc) {
    rows.push({ key: "actionDesc", label: "操作", value: actionDesc })
  }
  if (message) {
    rows.push({
      key: "message",
      label: failure ? "失败原因" : "说明",
      value: stripBracketWrap(message),
    })
  }

  const status: SurfaceAnswerDisplay["status"] = success
    ? "success"
    : failure
      ? "failure"
      : "unknown"

  const preview = actionDesc ?? stripBracketWrap(message ?? "") ?? ""
  return {
    status,
    statusLabel: success ? "执行成功" : failure ? "执行失败" : "",
    rows,
    preview,
  }
}

function parseUserHasRespondedOutput(raw: string): SurfaceAnswerDisplay | null {
  const trimmed = raw.trim()
  if (!trimmed) return null

  const match = trimmed.match(/User has responded:\s*(.+?)\.\s*You can now continue/i)
  const core = (match?.[1] ?? trimmed).trim()
  if (!core) return null

  const rows: SurfaceAnswerDisplayRow[] = []
  const fields = new Map<string, string>()

  const specialRe = /__([A-Za-z0-9_]+)="([^"]*)"/g
  let specialMatch: RegExpExecArray | null
  while ((specialMatch = specialRe.exec(core)) !== null) {
    fields.set(specialMatch[1], specialMatch[2])
  }

  if (fields.size > 0) {
    const successRaw = fields.get("success")
    const success = successRaw === "true" ? true : successRaw === "false" ? false : undefined
    const actionDesc = fields.get("actionDesc")
    const message = fields.get("message")

    if (actionDesc) {
      rows.push({ key: "actionDesc", label: "操作", value: actionDesc })
    }
    if (message) {
      rows.push({
        key: "message",
        label: success === false ? "失败原因" : "说明",
        value: stripBracketWrap(message),
      })
    }

    const status: SurfaceAnswerDisplay["status"] =
      success === true ? "success" : success === false ? "failure" : "unknown"
    return {
      status,
      statusLabel: success === true ? "执行成功" : success === false ? "执行失败" : "",
      rows,
      preview: actionDesc ?? stripBracketWrap(message ?? "") ?? "",
    }
  }

  const fieldRe = /"([^"]+)"="([^"]*)"/g
  let fieldMatch: RegExpExecArray | null
  while ((fieldMatch = fieldRe.exec(core)) !== null) {
    const label = fieldMatch[1]
    const value = normalizeFieldValue(fieldMatch[2])
    rows.push({ key: label, label, value })
  }

  if (!rows.length) return null

  return {
    status: "unknown",
    statusLabel: "",
    rows,
    preview: rows[0]?.value ?? "",
  }
}

export function formatAwaitSurfaceAnswerDisplay(input: {
  answers?: Record<string, unknown> | null
  output?: string
}): SurfaceAnswerDisplay | null {
  const answers = input.answers ?? {}
  const fromAnswers = buildFromStructuredAnswers(answers)
  if (fromAnswers) return fromAnswers

  const rely = firstAnswerValue(answers, A2UI_ACTION_AGENT_RELY_ANSWER_KEY)
  const fromOutput = parseUserHasRespondedOutput(input.output ?? "")
  if (fromOutput) return fromOutput

  const fromRely = parseUserHasRespondedOutput(rely ?? "")
  if (fromRely) return fromRely

  const fallback = (input.output ?? rely ?? "").trim()
  if (!fallback) return null

  return {
    status: "unknown",
    statusLabel: "",
    rows: [{ key: "summary", label: "回复", value: fallback }],
    preview: fallback.length > 80 ? `${fallback.slice(0, 80)}…` : fallback,
  }
}
