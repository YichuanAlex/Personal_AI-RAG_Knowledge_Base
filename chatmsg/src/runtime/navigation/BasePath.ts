/** 应用内导航占位（宿主可注入 vue-router） */
export class BasePath {
  static useAppNavigate(): (path: string) => void {
    return (path: string) => {
      if (typeof window !== "undefined") window.location.href = path
    }
  }
}
