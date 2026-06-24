import botAvatarUrl from "../widget/assets/机器人.svg"
import { getAgentrtHttpPrefix } from "./AgentrtHttp"

/** dgspace / 后端返回的头像 URL → 可在 <img> 中加载的地址 */
export function resolveAgentAvatarSrc(raw?: string | null): string {
  if (!raw || !String(raw).trim()) return botAvatarUrl
  const url = String(raw).trim()
  if (url.startsWith("http://") || url.startsWith("https://") || url.startsWith("data:")) return url
  if (url.startsWith("/agentrt/")) return url
  if (url.startsWith("/")) return `${getAgentrtHttpPrefix()}${url}`
  return url
}
