import { A2uiPipe } from "./A2uiPipe"

/**
 * 每个 Markdown 根容器复用单个 A2ui 渲染实例
 *
 * 缓存 A2ui、委托 setup 与 teardown。
 */
export class A2uiHost {
  private static readonly a2uiCache = new WeakMap<HTMLDivElement, A2uiPipe>()

  /**
   * 获取或创建与根容器绑定的 A2ui 渲染实例
   */
  static getOrCreate(root: HTMLDivElement): A2uiPipe {
    let m = A2uiHost.a2uiCache.get(root)
    if (!m) {
      m = new A2uiPipe()
      A2uiHost.a2uiCache.set(root, m)
    }
    return m
  }

  /**
   * 在容器上启用 A2UI 渲染管线
   */
  static setupA2ui(a2ui: A2uiPipe, root: HTMLDivElement): Promise<() => void> {
    return a2ui.setup(root)
  }
}