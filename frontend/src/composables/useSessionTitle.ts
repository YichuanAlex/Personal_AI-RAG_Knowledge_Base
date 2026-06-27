import { ref, watch, type Ref } from 'vue'
import { resolveSessionTitle } from '@/api/sessionMeta'
import { useWorkspaceStore } from '@/stores/workspace'
import { useSessionRuntimeStore } from '@/stores/sessionRuntime'

export function useSessionTitle(
  sessionId: Ref<string | undefined>,
  directory: Ref<string | undefined>,
) {
  const workspaceStore = useWorkspaceStore()
  const runtimeStore = useSessionRuntimeStore()
  const title = ref('')
  let loadSeq = 0

  function collectDirectories(primary?: string): string[] {
    const dirs = new Set<string>()
    const sid = sessionId.value
    if (primary) dirs.add(primary)
    if (sid) {
      const owner = runtimeStore.resolveOwner(sid, primary || workspaceStore.defaultWorkspace)
      if (owner) dirs.add(owner)
    }
    dirs.add(workspaceStore.defaultWorkspace)
    if (workspaceStore.activeWorkspace) dirs.add(workspaceStore.activeWorkspace)
    for (const ws of workspaceStore.workspaces) dirs.add(ws.directory)
    return [...dirs]
  }

  async function refresh() {
    const sid = sessionId.value
    const dir = directory.value
    if (!sid || !dir) {
      title.value = ''
      return
    }
    const seq = ++loadSeq
    const resolved = await resolveSessionTitle(sid, collectDirectories(dir))
    if (seq !== loadSeq) return
    title.value = resolved ?? ''
  }

  watch([sessionId, directory], () => { void refresh() }, { immediate: true })

  return { title, refreshTitle: refresh }
}
