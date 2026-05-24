/**
 * 会话路由参数解析
 *
 * 将 Solid Router 的 `params.id` 规范为「可同步、可拉消息的会话 id」，
 * 避免占位路径（如 `new`）被当成真实 id 导致错误分支与白屏。
 *
 * 核心功能：
 * - 从路由段解析已落库会话 id（`persistedFromRoute`）
 */
export class SessionRouteId {
  /**
   * 从路由 :id 解析「已落库的会话 id」
   *
   * `/session` 无 id、`/session/new` 等占位路径不应按真实会话拉消息；
   * 否则 Match 走「已有会话」分支却无消息，主区域白屏，欢迎语与居中输入也不会出现。
   *
   * @param id - 路由 params.id
   * @returns 可同步/可展示消息区的会话 id；占位则 undefined
   */
  static persistedFromRoute(id: string | undefined): string | undefined {
    if (id == null || id === "") return undefined
    if (id === "new") return undefined
    return id
  }
}
