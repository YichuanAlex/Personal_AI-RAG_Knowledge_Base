const REQUEST_TIMEOUT_MS = 12_000

async function fetchWithTimeout(
  url: string,
  init: RequestInit,
  timeoutMs = REQUEST_TIMEOUT_MS,
): Promise<Response> {
  const controller = new AbortController()
  const timer = setTimeout(() => controller.abort(), timeoutMs)
  try {
    return await fetch(url, { ...init, signal: controller.signal })
  } finally {
    clearTimeout(timer)
  }
}

/** POST /agentrt/session/:id/abort — 中止进行中的推理 */
export async function abortSession(sessionId: string, directory: string): Promise<void> {
  const url = `/agentrt/session/${encodeURIComponent(sessionId)}/abort?directory=${encodeURIComponent(directory)}`
  const res = await fetchWithTimeout(url, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      'X-Agentrt-Directory': encodeURIComponent(directory),
    },
    body: JSON.stringify({ sessionID: sessionId, directory }),
  })
  if (!res.ok) {
    throw new Error(`POST abort failed: ${res.status}`)
  }
}

/** DELETE /agentrt/session/:id — 删除前若 busy 则先 abort */
export async function deleteSession(sessionId: string, directory: string, busy = false): Promise<void> {
  if (busy) {
    try {
      await abortSession(sessionId, directory)
    } catch (e) {
      console.warn('Abort before delete failed, continuing delete:', e)
    }
  }
  const url = `/agentrt/session/${encodeURIComponent(sessionId)}?directory=${encodeURIComponent(directory)}`
  const res = await fetchWithTimeout(url, { method: 'DELETE' })
  if (!res.ok) {
    throw new Error(`DELETE session failed: ${res.status}`)
  }
}
