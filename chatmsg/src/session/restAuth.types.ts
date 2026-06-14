/** 宿主 / demo 注入会话 REST 上下文 — 对应 POST /session/{id}/rest_auth body */
export interface RestAuthBootstrap {
  /** Winex 已有 access_token（优先于凭据登录） */
  bearerToken?: string
  /** WiNEX host 根地址，如 http://172.17.1.102（Portal /base 由后端自动拼接） */
  loginUrl?: string
  username?: string
  password?: string
  userCode?: string
  /** 秒，相对过期 */
  expiresIn?: number
  /** 毫秒时间戳，绝对过期 */
  expireTimeEpochMs?: number
  currentOrgId?: string
  orgName?: string
  hospitalSoid?: string
  hospitalAreaId?: string
  loginTimeoutMs?: number
}

export type RestAuthRequiredReason = "logged_out" | "inject_failed" | "token_expired"

/** SessionPageView 在会话缺少有效 REST 登录态时回调宿主 */
export interface RestAuthRequiredInfo {
  sessionId: string
  reason: RestAuthRequiredReason
  message?: string
}

export type RestAuthBootstrapSource =
  | RestAuthBootstrap
  | (() => RestAuthBootstrap | Promise<RestAuthBootstrap | undefined> | undefined)
