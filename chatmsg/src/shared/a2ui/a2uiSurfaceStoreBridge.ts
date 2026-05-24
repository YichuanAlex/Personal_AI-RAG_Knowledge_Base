import type { SessionDataStore } from "../../session/SessionDataContext"

/** window 上供 A2uiRender 解析 SurfaceRequest.id（call id）的全局键 */
export const A2UI_SURFACE_STORE_WINDOW_KEY = "__a2ui_surface_store" as const

/** window 上供 A2uiRender 读取已完成 Surface ID 的全局键 */
export const A2UI_RESOLVED_SURFACE_IDS_KEY = "__a2ui_resolved_surface_ids" as const

/**
 * 由 SSE / 会话 REST 同步在 `store.surface` 变更后调用，
 * 供 `A2uiRender.postSurfaceAnswers` / `findSurfaceRequestID` 读取。
 */
export function publishA2uiSurfaceStore(surface: SessionDataStore["surface"] | undefined): void {
  ;(window as unknown as Record<string, unknown>)[A2UI_SURFACE_STORE_WINDOW_KEY] = surface
}

export function getA2uiSurfaceStore(): SessionDataStore["surface"] | undefined {
  const w = window as unknown as Record<string, unknown>
  return w[A2UI_SURFACE_STORE_WINDOW_KEY] as SessionDataStore["surface"] | undefined
}

/**
 * 由 `applyApiMessagesToStore` 在解析 message parts 时调用，
 * 将已回答/已完成的 surfaceId 写入 window，供 A2uiRender 跳过已处理的表单。
 */
export function publishA2uiResolvedSurfaceIds(ids: Set<string>): void {
  ;(window as unknown as Record<string, unknown>)[A2UI_RESOLVED_SURFACE_IDS_KEY] = ids
}

export function getA2uiResolvedSurfaceIds(): Set<string> {
  const w = window as unknown as Record<string, unknown>
  return (w[A2UI_RESOLVED_SURFACE_IDS_KEY] as Set<string>) ?? new Set()
}
