/** 路由性能埋点占位（宿主可替换实现） */
export const NavigationPerf = {
  mark(_label: string): void {},
  navParams(_info: Record<string, unknown>): void {},
  navMark(_info: Record<string, unknown>): void {},
}
