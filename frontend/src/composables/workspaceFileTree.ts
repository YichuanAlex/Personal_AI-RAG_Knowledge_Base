export interface WorkspaceFileNode {
  name: string
  path: string
  type: 'dir' | 'file'
  size?: number
  ext?: string
  mtime?: number
  children?: WorkspaceFileNode[]
  loading?: boolean
}

export async function fetchWorkspaceFileTree(
  directory: string,
  subPath: string,
): Promise<WorkspaceFileNode[]> {
  const res = await fetch('/api/workspace/file-tree', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ directory, subPath }),
  })
  if (!res.ok) throw new Error(`file-tree failed: ${res.status}`)
  const json = await res.json()
  if (json.success && Array.isArray(json.data)) {
    return (json.data as any[]).map((item) => ({
      name: item.name,
      path: item.path,
      type: item.type as 'dir' | 'file',
      size: item.size,
      ext: item.ext,
      mtime: item.mtime,
      loading: false,
    }))
  }
  return []
}

export function flattenVisibleNodes(
  nodes: WorkspaceFileNode[],
  depth = 0,
): { node: WorkspaceFileNode; depth: number }[] {
  const result: { node: WorkspaceFileNode; depth: number }[] = []
  for (const node of nodes) {
    result.push({ node, depth })
    if (node.type === 'dir' && node.children !== undefined) {
      result.push(...flattenVisibleNodes(node.children, depth + 1))
    }
  }
  return result
}

export function filterWorkspaceNodes(
  nodes: WorkspaceFileNode[],
  query: string,
): WorkspaceFileNode[] {
  const q = query.trim().toLowerCase()
  if (!q) return nodes
  return nodes.filter(
    (n) => n.name.toLowerCase().includes(q) || n.path.toLowerCase().includes(q),
  )
}
