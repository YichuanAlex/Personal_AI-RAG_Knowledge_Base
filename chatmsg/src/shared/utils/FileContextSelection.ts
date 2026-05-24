import type { FileSelection, SelectedLineRange } from "../types/file-workspace"

/** 编辑器行选区与 FileSelection 结构之间的转换 */
export class FileContextSelection {
  static fromLines(range: SelectedLineRange): FileSelection {
    const startLine = Math.min(range.start, range.end)
    const endLine = Math.max(range.start, range.end)
    return {
      startLine,
      endLine,
      startChar: 0,
      endChar: 0,
    }
  }

  static normalizeLineRange(range: SelectedLineRange): SelectedLineRange {
    if (range.start <= range.end) return range

    const startSide = range.side
    const endSide = range.endSide ?? startSide

    return {
      ...range,
      start: range.end,
      end: range.start,
      side: endSide,
      endSide: startSide !== endSide ? startSide : undefined,
    }
  }
}
