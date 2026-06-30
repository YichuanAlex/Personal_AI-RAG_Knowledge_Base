/** 文件预览 API 请求目标：directory + 相对 subPath，或绝对 subPath */
export interface FilePreviewTarget {
  directory: string
  subPath: string
}

function normalizeRoot(root: string): string {
  return root.replace(/\/+$/, '')
}

function stripRootPrefix(absPath: string, root: string): string | null {
  const normRoot = normalizeRoot(root)
  if (!normRoot) return null
  if (absPath === normRoot) return ''
  const prefix = normRoot + '/'
  if (absPath.startsWith(prefix)) return absPath.slice(prefix.length)
  return null
}

/**
 * 将 write_begin / 工具路径解析为 file-content 请求参数。
 * 优先会话 directory（?dir=），其次 activeWorkspace、defaultWorkspace。
 * 绝对路径拆成 directory + 文件名，便于后端按真实工作空间根读取。
 */
export function resolveFilePreviewTarget(
  rawPath: string,
  sessionDirectory: string | undefined,
  activeWorkspace: string,
  defaultWorkspace: string,
): FilePreviewTarget | null {
  const p = (rawPath || '').trim()
  if (!p) return null

  const roots = [
    sessionDirectory,
    activeWorkspace,
    defaultWorkspace,
  ]
    .filter((r): r is string => Boolean(r && r.trim()))
    .map(normalizeRoot)
  const uniqueRoots = [...new Set(roots)]

  if (p.startsWith('/')) {
    for (const root of uniqueRoots) {
      const sub = stripRootPrefix(p, root)
      if (sub !== null) {
        return { directory: root, subPath: sub }
      }
    }
    const lastSlash = p.lastIndexOf('/')
    if (lastSlash > 0) {
      return {
        directory: p.slice(0, lastSlash),
        subPath: p.slice(lastSlash + 1),
      }
    }
    return { directory: defaultWorkspace || 'default', subPath: p }
  }

  const directory = uniqueRoots[0] || defaultWorkspace || 'default'
  return { directory, subPath: p.replace(/^\.\//, '') }
}
