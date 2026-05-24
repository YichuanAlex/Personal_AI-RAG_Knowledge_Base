import { BackendUrl } from "../shared/utils/BackendUrl"

/** 解析 query / private yaml 路径对应的后端内容（供 PromptInput / PromptArea 注入） */
export async function resolveQueryFileContent(path: string, directory: string): Promise<string | null> {
  if (path.startsWith("query:")) {
    const parts = path.split(":")
    const scope = parts[1]
    const queryId = parts[2]
    const userId = scope === "personal" ? parts[3] : undefined
    const apiPath =
      scope === "personal" && userId
        ? `queries/personal/${queryId}/content`
        : `queries/library/${queryId}/content`
    const url =
      userId != null
        ? `${BackendUrl.getHttpApiBase()}/${apiPath}?user_id=${encodeURIComponent(userId)}`
        : `${BackendUrl.getHttpApiBase()}/${apiPath}?directory=${encodeURIComponent(directory)}`
    const res = await fetch(url)
    return res.ok ? res.text() : null
  }
  const privateMatch = path.match(/^private\/([^/]+)\/([^/]+)\.yaml$/)
  const queryId = privateMatch ? privateMatch[2] : path.replace(/^queries\//, "").replace(/\.yaml$/, "")
  const userId = privateMatch ? privateMatch[1] : undefined
  const apiPath = userId ? `queries/personal/${queryId}/content` : `queries/library/${queryId}/content`
  const url =
    userId != null
      ? `${BackendUrl.getHttpApiBase()}/${apiPath}?user_id=${encodeURIComponent(userId)}`
      : `${BackendUrl.getHttpApiBase()}/${apiPath}?directory=${encodeURIComponent(directory)}`
  const res = await fetch(url)
  return res.ok ? res.text() : null
}
