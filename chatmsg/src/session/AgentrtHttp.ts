const strip = (s: string | undefined): string | undefined => s?.trim() || undefined

let httpPrefixOverride: string | undefined

/** 嵌入场景由 SessionPageView 等宿主设置 API 前缀（默认 `/agentrt`） */
export function setAgentrtHttpPrefix(prefix: string): void {
  const p = strip(prefix)
  httpPrefixOverride = p || undefined
}

/** 相对同源的 AgentRT 代理前缀。 */
export function getAgentrtHttpPrefix(): string {
  return httpPrefixOverride ?? "/agentrt"
}

export function withDirectory(url: string, directory: string): string {
  const u = new URL(url, typeof window !== "undefined" ? window.location.origin : "http://localhost")
  u.searchParams.set("directory", directory)
  return u.pathname + u.search
}

/** 构造 SSE 事件流 URL（经反向代理到后端 `/event`，与 Session API 同属 Instance 作用域 Bus，避免 `/system/event` 广播全进程目录串流）。 */
export function getAgentrtSSEUrl(directory: string): string {
  const prefix = getAgentrtHttpPrefix()
  return `${prefix}/event?directory=${encodeURIComponent(directory)}`
}

/**
 * 开发联调时可在 `.env` 中设置默认 agent / 模型，对应 POST `prompt_async` 体。
 */
export function readAgentrtDefaultsFromEnv(): { agent: string; model: { providerID: string; modelID: string } } {
  const env = import.meta.env as {
    VITE_TEST_AGENT?: string
    VITE_TEST_MODEL_PROVIDER?: string
    VITE_TEST_MODEL_ID?: string
  }
  return {
    agent: strip(env.VITE_TEST_AGENT) ?? "build",
    model: {
      providerID: strip(env.VITE_TEST_MODEL_PROVIDER) ?? "wxp-dashscope",
      modelID: strip(env.VITE_TEST_MODEL_ID) ?? "glm-5.1",
    },
  }
}

/** 从 GET /config 解析 defaultAgent（对齐 agentrt.default-agent） */
export function configuredDefaultAgentFromConfig(config: unknown): string | undefined {
  if (!config || typeof config !== "object") return undefined
  const root = config as Record<string, unknown>
  const nested =
    root.data && typeof root.data === "object" ? (root.data as Record<string, unknown>) : root
  const da = nested.defaultAgent
  return typeof da === "string" && da.trim() ? da.trim() : undefined
}

/**
 * AgentRT 实例目录（ query `directory`），用于 `/agent`、`/provider` 等。
 * 宿主未传 `pickerWorkspaceDirectory` 且未调用 `provideAgentrtSessionDirectory` 时，
 * PromptArea 可回落到此环境变量（例如 `.env` 中 `VITE_AGENTRT_DIRECTORY=/path/to/instance`）。
 */
export function readAgentrtDefaultWorkspaceDirectory(): string {
  const env = import.meta.env as { VITE_AGENTRT_DIRECTORY?: string }
  return strip(env.VITE_AGENTRT_DIRECTORY) ?? ""
}

/** 开发联调默认用户 ID（写入 X-Agentrt-User-Id，触发数字分身 Git clone） */
export function readAgentrtUserIdFromEnv(): string {
  const env = import.meta.env as { VITE_AGENTRT_USER_ID?: string }
  return strip(env.VITE_AGENTRT_USER_ID) ?? ""
}

/** doppel 仓目录名 userCode（写入 X-Agentrt-User-Code，映射 numeric userId） */
export function readAgentrtUserCodeFromEnv(): string {
  const env = import.meta.env as { VITE_DEFAULT_USER_CODE?: string; VITE_AGENTRT_USER_CODE?: string }
  return strip(env.VITE_AGENTRT_USER_CODE) ?? strip(env.VITE_DEFAULT_USER_CODE) ?? ""
}

  /** REST auth 模拟登录默认值（loginUrl 为 WiNEX host 根，不含 /base） */
export interface RestAuthDefaults {
  loginUrl: string
  username: string
  password: string
  loginTimeoutMs: string
  currentOrgId: string
  orgName: string
  hospitalSoid: string
  hospitalAreaId: string
}

export function readRestAuthDefaultsFromEnv(): RestAuthDefaults {
  const env = import.meta.env as {
    VITE_REST_AUTH_LOGIN_URL?: string
    VITE_REST_AUTH_USERNAME?: string
    VITE_REST_AUTH_PASSWORD?: string
    VITE_REST_AUTH_LOGIN_TIMEOUT_MS?: string
    VITE_REST_AUTH_CURRENT_ORG_ID?: string
    VITE_REST_AUTH_ORG_NAME?: string
    VITE_REST_AUTH_HOSPITAL_SOID?: string
    VITE_REST_AUTH_HOSPITAL_AREA_ID?: string
  }
  return {
    loginUrl: strip(env.VITE_REST_AUTH_LOGIN_URL) ?? "",
    username: strip(env.VITE_REST_AUTH_USERNAME) ?? "",
    password: strip(env.VITE_REST_AUTH_PASSWORD) ?? "",
    loginTimeoutMs: strip(env.VITE_REST_AUTH_LOGIN_TIMEOUT_MS) ?? "15000",
    currentOrgId: strip(env.VITE_REST_AUTH_CURRENT_ORG_ID) ?? "",
    orgName: strip(env.VITE_REST_AUTH_ORG_NAME) ?? "",
    hospitalSoid: strip(env.VITE_REST_AUTH_HOSPITAL_SOID) ?? "",
    hospitalAreaId: strip(env.VITE_REST_AUTH_HOSPITAL_AREA_ID) ?? "",
  }
}

/** Winex 同源 cookie 入站 | demo 弹窗 POST /rest_auth */
export type RestAuthMode = "cookie" | "demo"

export function readRestAuthModeFromEnv(): RestAuthMode {
  const env = import.meta.env as { VITE_REST_AUTH_MODE?: string }
  return env.VITE_REST_AUTH_MODE === "cookie" ? "cookie" : "demo"
}

export function isCookieRestAuthMode(): boolean {
  return readRestAuthModeFromEnv() === "cookie"
}

/** cookie 模式下可选：本地联调 Bearer（生产由 Winex Set-Cookie，无需此项） */
export function readRestAuthBearerFromEnv(): string {
  const env = import.meta.env as { VITE_REST_AUTH_BEARER?: string }
  return strip(env.VITE_REST_AUTH_BEARER) ?? ""
}
