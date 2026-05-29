import type { FileDiff } from "../shared/sdk/client"

/** 单个文件或目录的 diff 类型：新增 / 删除 / 混合 */
export type DiffKind = "add" | "del" | "mix"

/** 根据 FileDiff 列表计算每个文件及父目录的 diff 类型（add/del/mix） */
export class DiffKindsComputer {
  /** 返回 path -> DiffKind 的 Map，目录取子节点合并结果 */
  compute(diffs: FileDiff[]): Map<string, DiffKind> {
    const merge = (a: DiffKind | undefined, b: DiffKind): DiffKind => {
      if (!a) return b
      if (a === b) return a
      return "mix"
    }

    const normalize = (p: string): string => p.replaceAll("\\\\", "/").replace(/\/+$/, "")

    const out = new Map<string, DiffKind>()
    for (const diff of diffs) {
      const file = normalize(diff.file)
      const kind: DiffKind = diff.status === "added" ? "add" : diff.status === "deleted" ? "del" : "mix"

      out.set(file, kind)

      const parts = file.split("/")
      for (const [idx] of parts.slice(0, -1).entries()) {
        const dir = parts.slice(0, idx + 1).join("/")
        if (!dir) continue
        out.set(dir, merge(out.get(dir), kind))
      }
    }
    return out
  }
}
