import {
  getAgentrtHttpPrefix,
  withDirectory,
} from "./AgentrtHttp"
import { getSessionRequestHeaders } from "./SessionApi"

export type DbDatasourceItem = {
  name: string
  dialect: string
  status: string
  latency_ms?: number | null
  selected?: boolean
  purpose?: string
  domains?: number
  tables?: number
}

export type DbStatusPayload = {
  current: string
  datasources: DbDatasourceItem[]
  schema_catalog_loaded?: boolean
  notice?: string
}

type AgentrtResult<T> = {
  code?: number
  message?: string
  data?: T
}

async function dbApiFetch(url: string, init: RequestInit = {}): Promise<Response> {
  const mergedHeaders: Record<string, string> = { ...getSessionRequestHeaders() }
  if (init.headers) {
    if (init.headers instanceof Headers) {
      init.headers.forEach((v, k) => {
        mergedHeaders[k] = v
      })
    } else if (Array.isArray(init.headers)) {
      for (const [k, v] of init.headers) mergedHeaders[k] = v
    } else {
      Object.assign(mergedHeaders, init.headers)
    }
  }
  return fetch(url, {
    ...init,
    credentials: "include",
    headers: mergedHeaders,
  })
}

async function parseResult<T>(res: Response): Promise<T | null> {
  if (res.status === 503) {
    return null
  }
  if (!res.ok) {
    return null
  }
  const json = (await res.json()) as AgentrtResult<T> | T
  if (json && typeof json === "object" && "code" in json) {
    const wrapped = json as AgentrtResult<T>
    if (wrapped.code !== 200) {
      return null
    }
    return wrapped.data ?? null
  }
  return json as T
}

/** GET /db/status — 数据源列表与连接状态（供 UI 下拉与状态灯） */
export async function fetchDbStatus(
  directory: string,
  sessionId?: string,
  refresh = false,
): Promise<DbStatusPayload | null> {
  const prefix = getAgentrtHttpPrefix()
  let url = withDirectory(`${prefix}/db/status`, directory)
  const u = new URL(url, typeof window !== "undefined" ? window.location.origin : "http://localhost")
  if (sessionId) {
    u.searchParams.set("sessionId", sessionId)
  }
  if (refresh) {
    u.searchParams.set("refresh", "true")
  }
  url = u.pathname + u.search
  const res = await dbApiFetch(url, { method: "GET" })
  return parseResult<DbStatusPayload>(res)
}

/** PATCH /session/:id/datasource — 切换会话 db_query 数据源偏好 */
export async function patchSessionDatasource(
  directory: string,
  sessionId: string,
  datasource: string,
): Promise<DbStatusPayload | null> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(
    `${prefix}/session/${encodeURIComponent(sessionId)}/datasource`,
    directory,
  )
  const res = await dbApiFetch(url, {
    method: "PATCH",
    body: JSON.stringify({ datasource }),
  })
  return parseResult<DbStatusPayload>(res)
}
