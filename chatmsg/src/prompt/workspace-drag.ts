/** 工作空间文件树拖拽到输入框时使用的 MIME 类型 */
export const WORKSPACE_NODE_DRAG_MIME = "application/x-lx-workspace-node"

export type WorkspaceDragNodePayload = {
  path: string
  name: string
  type: "dir" | "file"
}

export function buildWorkspaceDragPayload(node: WorkspaceDragNodePayload): string {
  return JSON.stringify(node)
}

export function parseWorkspaceDragPayload(raw: string): WorkspaceDragNodePayload | null {
  try {
    const data = JSON.parse(raw) as WorkspaceDragNodePayload
    if (!data || typeof data.path !== "string" || typeof data.name !== "string") return null
    if (data.type !== "dir" && data.type !== "file") return null
    return data
  } catch {
    return null
  }
}
