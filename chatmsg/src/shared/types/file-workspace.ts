/** 文件内字符级选区（与 explorer FileContext 一致） */
export type FileSelection = {
  startLine: number
  startChar: number
  endLine: number
  endChar: number
}

/** 行级选区（diff / 评论） */
export type SelectedLineRange = {
  start: number
  end: number
  side?: "additions" | "deletions"
  endSide?: "additions" | "deletions"
}
