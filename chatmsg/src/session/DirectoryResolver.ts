/** 解析目录所需的依赖：dir、decodeDir、projectsList、getChildProjectId、getProjectWorktree */
export interface DirectoryResolverDeps {
  dir: string | undefined
  decodeDir: (encoded: string) => string
  projectsList: () => Array<{ worktree: string; sandboxes?: string[] }>
  /** 根据 directory 取 child store 的 project id */
  getChildProjectId: (directory: string) => string | undefined
  /** 根据 project id 取 meta.worktree */
  getProjectWorktree: (projectId: string) => string | undefined
}

export class DirectoryResolver {
  /**
   * 解析出 directory（worktree），与侧边栏 currentProject().worktree 一致。
   */
  resolve(deps: DirectoryResolverDeps): string {
    const directory = deps.dir ? deps.decodeDir(deps.dir) : ""
    if (!directory) return ""
    const projects = deps.projectsList()
    const sandbox = projects.find((p) => p.sandboxes?.includes(directory))
    if (sandbox) return sandbox.worktree
    const direct = projects.find((p) => p.worktree === directory)
    if (direct) return direct.worktree
    const id = deps.getChildProjectId(directory)
    if (!id) return directory
    const root = deps.getProjectWorktree(id)
    if (!root) return directory
    const proj = projects.find((p) => p.worktree === root)
    return proj?.worktree ?? directory
  }
}
