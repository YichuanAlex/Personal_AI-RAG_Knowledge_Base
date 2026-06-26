/** 对齐 chatmsg sessionTodoUiState.isBatchExecutionActive 的侧栏判定 */

interface TodoRow {
  status?: string
}

function normalizeStatus(raw: unknown): string {
  return typeof raw === 'string' ? raw.toLowerCase() : 'pending'
}

function isCompletedStatus(status: string): boolean {
  return status === 'completed' || status === 'complete' || status === 'done'
}

function summarizeTodos(todos: TodoRow[]) {
  let completed = 0
  let hasInProgress = false
  for (const todo of todos) {
    const status = normalizeStatus(todo.status)
    if (status === 'in_progress') hasInProgress = true
    if (isCompletedStatus(status)) completed += 1
  }
  const allDone = todos.length > 0 && completed === todos.length
  return { completed, hasInProgress, allDone }
}

async function fetchOrchestratorState(
  sessionId: string,
  directory: string,
): Promise<string | undefined> {
  const res = await fetch(
    `/agentrt/session/${encodeURIComponent(sessionId)}/todo/orchestrate/status?directory=${encodeURIComponent(directory)}`,
  )
  if (!res.ok) return undefined
  const json = await res.json()
  const state = json?.state ?? json?.data?.state
  return typeof state === 'string' ? state.toUpperCase() : undefined
}

async function fetchSessionTodos(sessionId: string, directory: string): Promise<TodoRow[]> {
  const res = await fetch(
    `/agentrt/session/${encodeURIComponent(sessionId)}/todo?directory=${encodeURIComponent(directory)}`,
  )
  if (!res.ok) return []
  const json = await res.json()
  if (Array.isArray(json)) return json
  if (json && Array.isArray(json.data)) return json.data
  return []
}

/**
 * 会话是否仍处于「执行期」（编排 RUNNING/PAUSED、todo 批量执行、或 tracker busy）。
 * 用于避免子任务间隙的 session.status idle 误清除侧栏进行中图标。
 */
export async function isSessionExecutionActive(
  sessionId: string,
  directory: string,
  trackerBusy = false,
): Promise<boolean> {
  if (!sessionId || !directory) return false
  if (trackerBusy) return true

  try {
    const orchState = await fetchOrchestratorState(sessionId, directory)
    if (orchState === 'RUNNING' || orchState === 'PAUSED') return true
  } catch {
    /* 忽略 */
  }

  try {
    const todos = await fetchSessionTodos(sessionId, directory)
    if (!todos.length) return false
    const summary = summarizeTodos(todos)
    if (summary.hasInProgress) return true
    if (!summary.allDone && summary.completed > 0) return true
  } catch {
    /* 忽略 */
  }

  return false
}
