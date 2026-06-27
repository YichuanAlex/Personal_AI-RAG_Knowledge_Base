export interface SessionRow {
  id: string
  title?: string
}

export function parseSessionRows(json: unknown): SessionRow[] {
  if (Array.isArray(json)) return json as SessionRow[]
  if (json && typeof json === 'object') {
    const obj = json as Record<string, unknown>
    if (Array.isArray(obj.data)) return obj.data as SessionRow[]
    if (obj.data && typeof obj.data === 'object' && !Array.isArray(obj.data)) {
      const row = obj.data as SessionRow
      if (typeof row.id === 'string') return [row]
    }
    if (typeof obj.id === 'string') {
      return [{ id: obj.id, title: obj.title as string | undefined }]
    }
  }
  return []
}

function normalizeTitle(raw: string | undefined | null): string | null {
  const title = raw?.replace(/\u200b/g, '').trim()
  if (!title) return null
  if (title === 'New Session' || title === '新会话') return null
  return title
}

async function fetchTitleFromList(sessionId: string, directory: string): Promise<string | null> {
  const res = await fetch(`/agentrt/session?directory=${encodeURIComponent(directory)}`)
  if (!res.ok) return null
  const rows = parseSessionRows(await res.json())
  return normalizeTitle(rows.find((row) => row.id === sessionId)?.title)
}

async function fetchTitleFromDetail(sessionId: string, directory: string): Promise<string | null> {
  const res = await fetch(
    `/agentrt/session/${encodeURIComponent(sessionId)}?directory=${encodeURIComponent(directory)}`,
  )
  if (!res.ok) return null
  const rows = parseSessionRows(await res.json())
  const row = rows.find((item) => item.id === sessionId) ?? rows[0]
  return normalizeTitle(row?.title)
}

function extractFirstUserText(json: unknown): string | null {
  const payload = json as { data?: unknown[] }
  const list = Array.isArray(payload?.data) ? payload.data : Array.isArray(json) ? json : []
  for (const msg of list) {
    if (!msg || typeof msg !== 'object') continue
    const record = msg as {
      info?: { messageType?: string }
      parts?: Array<{ type?: string; text?: string; synthetic?: boolean }>
    }
    if (record.info?.messageType?.toLowerCase() !== 'user') continue
    for (const part of record.parts ?? []) {
      if (part.type === 'text' && !part.synthetic && part.text?.trim()) {
        return part.text.trim().slice(0, 50)
      }
    }
  }
  return null
}

async function fetchTitleFromFirstMessage(sessionId: string): Promise<string | null> {
  const res = await fetch(`/agentrt/session/${encodeURIComponent(sessionId)}/message?limit=20`)
  if (!res.ok) return null
  return extractFirstUserText(await res.json())
}

/** 与侧边栏一致：优先列表 API，再单条详情，最后用首条用户消息摘要 */
export async function resolveSessionTitle(
  sessionId: string,
  directories: string[],
): Promise<string | null> {
  const dirs = [...new Set(directories.filter(Boolean))]
  for (const dir of dirs) {
    const fromList = await fetchTitleFromList(sessionId, dir)
    if (fromList) return fromList
  }
  for (const dir of dirs) {
    const fromDetail = await fetchTitleFromDetail(sessionId, dir)
    if (fromDetail) return fromDetail
  }
  return fetchTitleFromFirstMessage(sessionId)
}
