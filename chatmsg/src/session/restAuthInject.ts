import type { RestAuthDefaults } from "./AgentrtHttp"
import { isCookieRestAuthMode } from "./AgentrtHttp"
import {
  fetchSessionRestAuth,
  fetchWorkspaceRestAuth,
  postRestAuthContext,
  postRestAuthInject,
  syncWorkspaceRestToSession,
  type RestAuthResult,
} from "./SessionApi"
import type { RestAuthBootstrap, RestAuthBootstrapSource } from "./restAuth.types"

const DEMO_REST_AUTH_STORAGE_KEY = "agentrt:demoRestAuth"

/** demo / 联调：全局登录凭据，登录成功后写入，供批量与懒注入复用 */
let globalRestAuth: RestAuthDefaults | null = null
let globalRestAuthBootstrap: RestAuthBootstrap | null = null
let globalUserCode = ""

export function setGlobalRestAuth(auth: RestAuthDefaults, userCode?: string): void {
  globalRestAuth = auth
  globalRestAuthBootstrap = restAuthDefaultsToBootstrap(auth)
  globalUserCode = userCode ?? auth.username
}

export function setGlobalRestAuthBootstrap(bootstrap: RestAuthBootstrap, userCode?: string): void {
  globalRestAuthBootstrap = bootstrap
  globalRestAuth = bootstrapToRestAuthDefaults(bootstrap)
  globalUserCode = userCode ?? bootstrap.userCode ?? bootstrap.username ?? ""
}

export function getGlobalRestAuth(): RestAuthDefaults | null {
  return globalRestAuth
}

export function getGlobalRestAuthBootstrap(): RestAuthBootstrap | null {
  return globalRestAuthBootstrap
}

export function getGlobalRestAuthUserCode(): string {
  return globalUserCode
}

export function clearGlobalRestAuth(): void {
  globalRestAuth = null
  globalRestAuthBootstrap = null
  globalUserCode = ""
  try {
    sessionStorage.removeItem(DEMO_REST_AUTH_STORAGE_KEY)
  } catch {
    /* ignore */
  }
}

/** demo：刷新页面后恢复凭据（不含 token，仅 loginUrl/username/password） */
export function persistDemoRestAuth(auth: RestAuthDefaults): void {
  try {
    sessionStorage.setItem(DEMO_REST_AUTH_STORAGE_KEY, JSON.stringify(auth))
  } catch {
    /* ignore */
  }
}

export function restoreDemoRestAuth(): RestAuthDefaults | null {
  try {
    const raw = sessionStorage.getItem(DEMO_REST_AUTH_STORAGE_KEY)
    if (!raw) return null
    return JSON.parse(raw) as RestAuthDefaults
  } catch {
    return null
  }
}

export async function resolveRestAuthBootstrap(
  source?: RestAuthBootstrapSource,
): Promise<RestAuthBootstrap | undefined> {
  if (!source) return undefined
  if (typeof source === "function") {
    const resolved = await source()
    return resolved ?? undefined
  }
  return source
}

function restAuthDefaultsToBootstrap(auth: RestAuthDefaults): RestAuthBootstrap {
  return {
    loginUrl: auth.loginUrl,
    username: auth.username,
    password: auth.password,
    currentOrgId: auth.currentOrgId,
    orgName: auth.orgName,
    hospitalSoid: auth.hospitalSoid,
    hospitalAreaId: auth.hospitalAreaId,
    loginTimeoutMs: Number(auth.loginTimeoutMs) || 15000,
  }
}

function bootstrapToRestAuthDefaults(bootstrap: RestAuthBootstrap): RestAuthDefaults {
  return {
    loginUrl: bootstrap.loginUrl ?? "",
    username: bootstrap.username ?? "",
    password: bootstrap.password ?? "",
    loginTimeoutMs: String(bootstrap.loginTimeoutMs ?? 15000),
    currentOrgId: bootstrap.currentOrgId ?? "",
    orgName: bootstrap.orgName ?? "",
    hospitalSoid: bootstrap.hospitalSoid ?? "",
    hospitalAreaId: bootstrap.hospitalAreaId ?? "",
  }
}

/** 宿主 / demo 共用：向指定 session 注入 REST 上下文 */
export async function injectRestAuthForSession(
  sessionId: string,
  directory: string,
  ctx: RestAuthBootstrap,
): Promise<RestAuthResult> {
  return postRestAuthInject(directory, sessionId, ctx)
}

export async function injectRestAuthToSession(
  sessionId: string,
  directory: string,
  auth?: RestAuthDefaults,
): Promise<RestAuthResult> {
  const creds = auth ?? globalRestAuth
  if (!creds) {
    return { ok: false, message: "无全局登录凭据" }
  }
  return postRestAuthContext(creds, directory, sessionId)
}

/** 登录成功后：为尚未 logged_in 的会话批量补注入 */
export async function injectRestAuthToAllSessions(
  sessionIds: string[],
  directory: string,
  ctx?: RestAuthBootstrap | RestAuthDefaults,
): Promise<{ injected: number; failed: number }> {
  if (isCookieRestAuthMode()) {
    return { injected: 0, failed: 0 }
  }
  let bootstrap: RestAuthBootstrap | null = null
  if (ctx) {
    bootstrap = typeof (ctx as RestAuthDefaults).loginTimeoutMs === "string"
      ? restAuthDefaultsToBootstrap(ctx as RestAuthDefaults)
      : ctx as RestAuthBootstrap
  } else {
    bootstrap = globalRestAuthBootstrap
  }
  if (!bootstrap || sessionIds.length === 0) {
    return { injected: 0, failed: 0 }
  }
  let injected = 0
  let failed = 0
  await Promise.all(
    sessionIds.map(async (sid) => {
      const existing = await fetchSessionRestAuth(sid, directory)
      if (existing.ok) return
      const r = await postRestAuthInject(directory, sid, bootstrap)
      if (r.ok) injected++
      else failed++
    }),
  )
  return { injected, failed }
}

/** 切换 session 或新建 session 时：工作区已登录则同步到该 session */
export async function ensureSessionRestAuth(
  sessionId: string,
  directory: string,
  bootstrap?: RestAuthBootstrapSource,
): Promise<RestAuthResult | null> {
  if (isCookieRestAuthMode()) {
    return fetchSessionRestAuth(sessionId, directory)
  }
  const workspace = await fetchWorkspaceRestAuth(directory)
  if (workspace.ok) {
    const synced = await syncWorkspaceRestToSession(directory, sessionId)
    if (synced.ok && synced.userCode) {
      globalUserCode = synced.userCode
    }
    return synced.ok ? synced : fetchSessionRestAuth(sessionId, directory)
  }
  const ctx = await resolveRestAuthBootstrap(bootstrap ?? globalRestAuthBootstrap ?? undefined)
  if (!ctx) return null
  const existing = await fetchSessionRestAuth(sessionId, directory)
  if (existing.ok) {
    if (existing.userCode) globalUserCode = existing.userCode
    return existing
  }
  const r = await injectRestAuthForSession(sessionId, directory, ctx)
  if (r.ok && r.userCode) globalUserCode = r.userCode
  return r
}

/** embed：按 bootstrap 注入；无 bootstrap 且 logged_out 时返回 false */
export async function applyRestAuthBootstrapIfNeeded(
  sessionId: string,
  directory: string,
  bootstrap?: RestAuthBootstrapSource,
): Promise<RestAuthResult> {
  if (isCookieRestAuthMode()) {
    return fetchSessionRestAuth(sessionId, directory)
  }
  const existing = await fetchSessionRestAuth(sessionId, directory)
  if (existing.ok) return existing

  const ctx = await resolveRestAuthBootstrap(bootstrap)
  if (!ctx) {
    return { ok: false, message: "logged_out" }
  }
  return injectRestAuthForSession(sessionId, directory, ctx)
}
