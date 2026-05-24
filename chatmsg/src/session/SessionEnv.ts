const strip = (s: string | undefined): string | undefined => s?.trim() || undefined

/**
 * 从环境变量获取会话目录：
 * 先 `VITE_SESSION_TEST_DIRECTORY`，否则 `VITE_DEFAULT_DIRECTORY`。
 */
export function getSessionDirectoryFromEnv(): string | undefined {
  const a = strip((import.meta.env as { VITE_SESSION_TEST_DIRECTORY?: string }).VITE_SESSION_TEST_DIRECTORY)
  if (a) {
    return a
  }
  return strip((import.meta.env as { VITE_DEFAULT_DIRECTORY?: string }).VITE_DEFAULT_DIRECTORY)
}
