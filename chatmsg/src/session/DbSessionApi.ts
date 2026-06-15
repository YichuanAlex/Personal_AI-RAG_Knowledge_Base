import {
  getAgentrtHttpPrefix,
  withDirectory,
} from "./AgentrtHttp"
import { getSessionRequestHeaders } from "./SessionApi"

export type DatasourceStatus = "available" | "unavailable" | "pending" | "unknown"

export type DatasourceAuth = {
  jdbcUrl: string
  username: string
  password: string
  driverClassName: string
  connectionTimeoutMs: string
}

export type DatasourceItem = {
  kind: "db"
  id: string
  name: string
  description?: string
  dialect: string
  status: DatasourceStatus
  sessionEnabled: boolean
  latency_ms?: number | null
  domains?: number
  tables?: number
  auth?: DatasourceAuth
}

export type DatasourceListPayload = {
  items: DatasourceItem[]
  count: number
  current: string
  activeDatasourceId?: string
  schema_catalog_loaded?: boolean
  notice?: string
  /** @deprecated 兼容旧 /db/status 字段 */
  datasources?: DatasourceItem[]
}

/** @deprecated 使用 DatasourceListPayload */
export type DbStatusPayload = DatasourceListPayload

/** @deprecated 使用 DatasourceItem */
export type DbDatasourceItem = DatasourceItem

export type DbConnectResult = {
  ok: boolean
  message?: string
  username?: string
}

type AgentrtResult<T> = {
  code?: number
  message?: string
  data?: T
}

async function dbApiFetch(url: string, init: RequestInit = {}): Promise<Response> {
  const mergedHeaders: Record<string, string> = {
    "Content-Type": "application/json",
    ...getSessionRequestHeaders(),
  }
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

function parseDbConnectResponse(raw: string, resOk: boolean): DbConnectResult {
  if (!resOk) {
    let msg = "HTTP error"
    try {
      const err = JSON.parse(raw) as Record<string, unknown>
      if (typeof err.message === "string") msg = String(err.message)
      else if (typeof err.error === "string") msg = String(err.error)
    } catch {
      msg = raw.length > 120 ? raw.slice(0, 120) + "…" : raw
    }
    return { ok: false, message: msg }
  }
  const j = JSON.parse(raw) as Record<string, unknown>
  const data = (j.data != null ? j.data : j) as Record<string, unknown>
  const status = typeof data.status === "string" ? data.status : ""
  return {
    ok: status === "connected",
    username: typeof data.username === "string" ? data.username : undefined,
    message: typeof j.message === "string" ? j.message : undefined,
  }
}

/** GET /db/datasources — 数据源列表 + 工作区选中/连接状态 */
export async function fetchDatasourceList(
  directory: string,
  sessionId?: string,
): Promise<DatasourceListPayload | null> {
  const prefix = getAgentrtHttpPrefix()
  let url = withDirectory(`${prefix}/db/datasources`, directory)
  const u = new URL(url, typeof window !== "undefined" ? window.location.origin : "http://localhost")
  if (sessionId) {
    u.searchParams.set("sessionId", sessionId)
  }
  url = u.pathname + u.search
  const res = await dbApiFetch(url, { method: "GET" })
  return parseResult<DatasourceListPayload>(res)
}

/** PATCH /workspace/datasource — 工作区级数据源互斥开关 */
export async function patchWorkspaceDatasource(
  directory: string,
  id: string,
  enabled: boolean,
): Promise<DatasourceListPayload | null> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/workspace/datasource`, directory)
  const res = await dbApiFetch(url, {
    method: "PATCH",
    body: JSON.stringify({ id, enabled }),
  })
  return parseResult<DatasourceListPayload>(res)
}

/** POST /workspace/db_connect — 测试连接并写入工作区态 */
export async function postWorkspaceDbConnect(
  directory: string,
  datasourceId: string,
  auth: DatasourceAuth,
): Promise<DbConnectResult> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/workspace/db_connect`, directory)
  const res = await dbApiFetch(url, {
    method: "POST",
    body: JSON.stringify({
      datasourceId,
      jdbcUrl: auth.jdbcUrl,
      username: auth.username,
      password: auth.password,
      driverClassName: auth.driverClassName,
      connectionTimeoutMs: Number(auth.connectionTimeoutMs) || 5000,
    }),
  })
  const raw = await res.text()
  return parseDbConnectResponse(raw, res.ok)
}

/** POST /workspace/db_connect/sync — 同步工作区数据源态到会话 */
export async function syncWorkspaceDbToSession(
  directory: string,
  sessionId: string,
): Promise<DbConnectResult> {
  if (!sessionId?.trim()) {
    return { ok: false, message: "sessionId is required" }
  }
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/workspace/db_connect/sync`, directory)
  const res = await dbApiFetch(url, {
    method: "POST",
    body: JSON.stringify({ sessionId }),
  })
  const raw = await res.text()
  return parseDbConnectResponse(raw, res.ok)
}

/** @deprecated 使用 fetchDatasourceList */
export async function fetchDbStatus(
  directory: string,
  sessionId?: string,
  refresh = false,
): Promise<DatasourceListPayload | null> {
  return fetchDatasourceList(directory, sessionId)
}

/** @deprecated 使用 patchWorkspaceDatasource */
export async function patchSessionDatasource(
  directory: string,
  sessionId: string,
  datasource: string,
): Promise<DatasourceListPayload | null> {
  void sessionId
  return patchWorkspaceDatasource(directory, datasource, true)
}

export function datasourceStatusClass(status: DatasourceStatus | string | undefined): string {
  if (status === "available") return "session-ds-dot--available"
  if (status === "unavailable") return "session-ds-dot--unavailable"
  if (status === "pending") return "session-ds-dot--pending"
  return "session-ds-dot--unknown"
}

export function datasourceAuthToForm(auth: DatasourceAuth): DatasourceAuth {
  return {
    jdbcUrl: auth.jdbcUrl ?? "",
    username: auth.username ?? "",
    password: auth.password ?? "",
    driverClassName: auth.driverClassName ?? "",
    connectionTimeoutMs: String(auth.connectionTimeoutMs ?? "5000"),
  }
}

export function resolveDatasourceLabel(
  activeId: string,
  emptyLabel: string,
): string {
  return activeId?.trim() ? activeId.trim() : emptyLabel
}
