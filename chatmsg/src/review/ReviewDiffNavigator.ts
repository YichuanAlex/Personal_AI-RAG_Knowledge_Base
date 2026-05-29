import { Encode } from "../shared/agutils/Encode"

/** 评审 diff 导航依赖：reviewScroll 容器、viewSetScroll、reviewOpen/setOpen、setTree */
export interface ReviewDiffNavigatorDeps {
  reviewScroll: () => HTMLDivElement | undefined
  viewSetScroll: (tab: string, pos: { x: number; y: number }) => void
  reviewOpen: () => string[] | undefined
  reviewSetOpen: (paths: string[]) => void
  setTree: (updates: { activeDiff?: string; pendingDiff?: string }) => void
}

/** 评审面板中按文件路径滚动、聚焦、获取 diff 元素 top */
export class ReviewDiffNavigator {
  /** 根据文件路径生成 diff 元素的 dom id */
  diffId(path: string): string | undefined {
    const sum = Encode.checksum(path)
    if (!sum) return
    return `session-review-diff-${sum}`
  }

  /** 计算指定 path 的 diff 元素在 reviewScroll 内的 scrollTop */
  diffTop(deps: ReviewDiffNavigatorDeps, path: string): number | undefined {
    const root = deps.reviewScroll()
    if (!root) return

    const id = this.diffId(path)
    if (!id) return

    const el = document.getElementById(id)
    if (!(el instanceof HTMLElement)) return
    if (!root.contains(el)) return

    const a = el.getBoundingClientRect()
    const b = root.getBoundingClientRect()
    return a.top - b.top + root.scrollTop
  }

  /** 将评审滚动容器滚动到指定 path 的 diff */
  scrollTo(deps: ReviewDiffNavigatorDeps, path: string): boolean {
    const root = deps.reviewScroll()
    if (!root) return false

    const top = this.diffTop(deps, path)
    if (top === undefined) return false

    deps.viewSetScroll("review", { x: root.scrollLeft, y: top })
    root.scrollTo({ top, behavior: "auto" })
    return true
  }

  /** 将 path 加入 reviewOpen 并设为 activeDiff、pendingDiff */
  focus(deps: ReviewDiffNavigatorDeps, path: string): void {
    const current = deps.reviewOpen() ?? []
    if (!current.includes(path)) deps.reviewSetOpen([...current, path])
    deps.setTree({ activeDiff: path, pendingDiff: path })
  }
}
