import {
  getAgentrtHttpPrefix,
  withDirectory,
} from "./AgentrtHttp"
import { getSessionRequestHeaders } from "./SessionApi"

export type AgentSkillItem = {
  name: string
  description?: string
  bundleId?: string
  category?: string
  trigger?: string
  priority?: number
}

type AgentrtResult<T> = {
  code?: number
  message?: string
  data?: T
}

async function skillApiFetch(url: string): Promise<Response> {
  return fetch(url, {
    method: "GET",
    credentials: "include",
    headers: getSessionRequestHeaders(),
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

/** GET /skill?agent= — 当前智能体/分身绑定的技能列表 */
export async function fetchAgentSkills(
  directory: string,
  agentName: string,
  sessionId?: string,
): Promise<AgentSkillItem[] | null> {
  if (!directory || !agentName) {
    return null
  }
  const prefix = getAgentrtHttpPrefix()
  let url = withDirectory(`${prefix}/skill`, directory)
  const u = new URL(url, typeof window !== "undefined" ? window.location.origin : "http://localhost")
  u.searchParams.set("agent", agentName)
  if (sessionId) {
    u.searchParams.set("sessionId", sessionId)
  }
  url = u.pathname + u.search
  const res = await skillApiFetch(url)
  return parseResult<AgentSkillItem[]>(res)
}
