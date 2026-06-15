import {
  getAgentrtHttpPrefix,
  withDirectory,
  type RestAuthDefaults,
} from "./AgentrtHttp"
import { getSessionRequestHeaders } from "./SessionApi"

export type ConnectorKind = "mcp" | "rest"

export type ConnectorStatus = "available" | "unavailable" | "pending" | "unknown"

export type RestConnectorAuth = {
  loginUrl: string
  username: string
  password: string
  loginTimeoutMs: string
  currentOrgId: string
  orgName: string
  hospitalSoid: string
  hospitalAreaId: string
}

export type McpConnectorAuth = Record<string, string>

export type ConnectorItem = {
  kind: ConnectorKind
  id: string
  name: string
  description?: string
  status: ConnectorStatus
  sessionEnabled: boolean
  auth?: RestConnectorAuth | McpConnectorAuth
  mcpFormType?: string
}

export type ConnectorListPayload = {
  items: ConnectorItem[]
  count: number
  activeRestConnectorId?: string
}

type AgentrtResult<T> = {
  code?: number
  message?: string
  data?: T
}

async function connectorApiFetch(url: string, init: RequestInit = {}): Promise<Response> {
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

/** GET /connector?agent= — 当前智能体/分身绑定的连接器列表 */
export async function fetchAgentConnectors(
  directory: string,
  agentName: string,
  sessionId?: string,
): Promise<ConnectorListPayload | null> {
  if (!directory || !agentName) {
    return null
  }
  const prefix = getAgentrtHttpPrefix()
  let url = withDirectory(`${prefix}/connector`, directory)
  const u = new URL(url, typeof window !== "undefined" ? window.location.origin : "http://localhost")
  u.searchParams.set("agent", agentName)
  if (sessionId) {
    u.searchParams.set("sessionId", sessionId)
  }
  url = u.pathname + u.search
  const res = await connectorApiFetch(url, { method: "GET" })
  return parseResult<ConnectorListPayload>(res)
}

/** PATCH /workspace/connector — 工作区级 REST 连接器互斥开关（欢迎页无 sessionId 可用） */
export async function patchWorkspaceConnector(
  directory: string,
  agentName: string,
  kind: ConnectorKind,
  id: string,
  enabled: boolean,
): Promise<ConnectorListPayload | null> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/workspace/connector`, directory)
  const res = await connectorApiFetch(url, {
    method: "PATCH",
    body: JSON.stringify({ kind, id, enabled, agent: agentName }),
  })
  return parseResult<ConnectorListPayload>(res)
}

export type McpAuthResult = {
  serverId: string
  configured: string
}

/** POST /session/:id/mcp_auth — 保存内置 MCP 连接器凭据（tdx/img/tfs） */
export async function postSessionMcpAuth(
  directory: string,
  sessionId: string,
  serverId: string,
  env: McpConnectorAuth,
): Promise<McpAuthResult | null> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(
    `${prefix}/session/${encodeURIComponent(sessionId)}/mcp_auth`,
    directory,
  )
  const res = await connectorApiFetch(url, {
    method: "POST",
    body: JSON.stringify({ serverId, env }),
  })
  return parseResult<McpAuthResult>(res)
}

/** PATCH /session/:id/connector — 切换本会话 MCP 连接器启用状态 */
export async function patchSessionConnector(
  directory: string,
  sessionId: string,
  agentName: string,
  kind: ConnectorKind,
  id: string,
  enabled: boolean,
): Promise<ConnectorListPayload | null> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(
    `${prefix}/session/${encodeURIComponent(sessionId)}/connector`,
    directory,
  )
  const res = await connectorApiFetch(url, {
    method: "PATCH",
    body: JSON.stringify({ kind, id, enabled, agent: agentName }),
  })
  return parseResult<ConnectorListPayload>(res)
}

export function connectorStatusClass(status: ConnectorStatus | undefined): string {
  if (status === "available") return "session-connector-dot--available"
  if (status === "unavailable") return "session-connector-dot--unavailable"
  if (status === "pending") return "session-connector-dot--pending"
  return "session-connector-dot--unknown"
}

export function connectorKindLabel(kind: ConnectorKind): string {
  return kind === "mcp" ? "MCP" : "REST"
}

export function restConnectorAuthToDefaults(auth: RestConnectorAuth): RestAuthDefaults {
  return {
    loginUrl: auth.loginUrl ?? "",
    username: auth.username ?? "",
    password: auth.password ?? "",
    loginTimeoutMs: String(auth.loginTimeoutMs ?? "15000"),
    currentOrgId: auth.currentOrgId ?? "",
    orgName: auth.orgName ?? "",
    hospitalSoid: auth.hospitalSoid ?? "",
    hospitalAreaId: auth.hospitalAreaId ?? "",
  }
}
