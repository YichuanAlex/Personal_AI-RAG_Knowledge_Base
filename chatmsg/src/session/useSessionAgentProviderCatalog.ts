import { computed, ref, watch, type ComputedRef } from "vue"
import { fetchAgents, fetchProviders, agentrtUserIdRef, agentrtUserCodeRef, getAgentrtUserId } from "./SessionApi"
import type { AgentOption, ProviderOption } from "../sespage/SessionMainColumn.types"

/** 模块级缓存：同一 directory 的 catalog 数据供新组件实例立即使用，避免渲染时序竞争导致显示原始名称 */
const catalogCache = new Map<string, { agentsAll: AgentOption[]; providers: ProviderOption[] }>()

function catalogCacheKey(dir: string, userId: string | null, userCode: string | null): string {
  return `${dir}|${userId ?? ""}|uc:${userCode ?? ""}`
}

function catalogWatchSignature(
  dir: string,
  userId: string | null,
  userCode: string | null,
  agents: AgentOption[] | undefined,
  providers: ProviderOption[] | undefined,
): string {
  const a = agents === undefined ? "fetch" : `override:${agents.length}`
  const p = providers === undefined ? "fetch" : `override:${providers.length}`
  return `${catalogCacheKey(dir, userId, userCode)}|${a}|${p}`
}

function sameAgentCatalog(a: AgentOption[], b: AgentOption[]): boolean {
  if (a.length !== b.length) return false
  for (let i = 0; i < a.length; i++) {
    if (a[i].name !== b[i].name) return false
    if ((a[i].display_name ?? "") !== (b[i].display_name ?? "")) return false
  }
  return true
}

function sameProviderCatalog(a: ProviderOption[], b: ProviderOption[]): boolean {
  if (a.length !== b.length) return false
  for (let i = 0; i < a.length; i++) {
    if (a[i].id !== b[i].id) return false
    const am = a[i].models ?? {}
    const bm = b[i].models ?? {}
    const aKeys = Object.keys(am)
    const bKeys = Object.keys(bm)
    if (aKeys.length !== bKeys.length) return false
    for (const k of aKeys) {
      if (!bm[k]) return false
      if ((am[k].name ?? am[k].id ?? k) !== (bm[k].name ?? bm[k].id ?? k)) return false
    }
  }
  return true
}

/**
 * 未由宿主传入 `agents` / `providers` 时，按工作区 directory 从 AgentRT 拉取 `/agent` 与 `/provider`。
 * 显式传入（含空数组）则完全使用传入数据，不发起请求。
 */
export function useSessionAgentProviderCatalog(
  getDirectory: () => string,
  getPropsAgents: () => AgentOption[] | undefined,
  getPropsProviders: () => ProviderOption[] | undefined,
): {
  agents: ComputedRef<AgentOption[]>
  allAgents: ComputedRef<AgentOption[]>
  providers: ComputedRef<ProviderOption[]>
} {
  const fetchedAgents = ref<AgentOption[]>([])
  const fetchedAgentsAll = ref<AgentOption[]>([])
  const fetchedProviders = ref<ProviderOption[]>([])
  let loadSeq = 0
  let lastWatchSig = ""

  // 创建时立即从缓存填充，保证首帧渲染有正确的显示名称
  const initDir = getDirectory()
  const cached = initDir ? catalogCache.get(catalogCacheKey(initDir, getAgentrtUserId(), agentrtUserCodeRef.value)) : undefined
  if (cached) {
    fetchedAgentsAll.value = cached.agentsAll
    fetchedAgents.value = cached.agentsAll.filter((a) => !a.hidden && a.mode !== "subagent")
    fetchedProviders.value = cached.providers
  }

  async function loadFromBackend() {
    const needAgents = getPropsAgents() === undefined
    const needProviders = getPropsProviders() === undefined
    if (!needAgents && !needProviders) return

    const dir = getDirectory()
    if (!dir) return
    const seq = ++loadSeq
    try {
      const [agents, providers] = await Promise.all([fetchAgents(dir), fetchProviders(dir)])
      if (seq !== loadSeq) return
      if (needAgents) {
        const nextAll = agents as AgentOption[]
        const next = nextAll.filter((a) => !a.hidden && a.mode !== "subagent") as AgentOption[]
        if (!sameAgentCatalog(fetchedAgents.value, next)) fetchedAgents.value = next
        if (!sameAgentCatalog(fetchedAgentsAll.value, nextAll)) fetchedAgentsAll.value = nextAll
      }
      if (needProviders) {
        const next = providers.all as ProviderOption[]
        if (!sameProviderCatalog(fetchedProviders.value, next)) fetchedProviders.value = next
      }
      catalogCache.set(catalogCacheKey(dir, getAgentrtUserId(), agentrtUserCodeRef.value), {
        agentsAll: fetchedAgentsAll.value,
        providers: fetchedProviders.value,
      })
    } catch {
      if (seq !== loadSeq) return
      const fallback = catalogCache.get(catalogCacheKey(dir, getAgentrtUserId(), agentrtUserCodeRef.value))
      if (needAgents && fetchedAgents.value.length === 0 && fallback?.agentsAll.length) {
        fetchedAgentsAll.value = fallback.agentsAll
        fetchedAgents.value = fallback.agentsAll.filter((a) => !a.hidden && a.mode !== "subagent")
      }
      if (needProviders && fetchedProviders.value.length === 0 && fallback?.providers.length) {
        fetchedProviders.value = fallback.providers
      }
    }
  }

  watch(
    () => {
      const dir = getDirectory()
      void agentrtUserIdRef.value
      void agentrtUserCodeRef.value
      return catalogWatchSignature(dir, getAgentrtUserId(), agentrtUserCodeRef.value, getPropsAgents(), getPropsProviders())
    },
    (sig) => {
      if (sig === lastWatchSig) return
      lastWatchSig = sig
      const dir = getDirectory()
      const cachedNow = dir ? catalogCache.get(catalogCacheKey(dir, getAgentrtUserId(), agentrtUserCodeRef.value)) : undefined
      if (cachedNow && getPropsAgents() === undefined) {
        fetchedAgentsAll.value = cachedNow.agentsAll
        fetchedAgents.value = cachedNow.agentsAll.filter((a) => !a.hidden && a.mode !== "subagent")
      }
      if (cachedNow && getPropsProviders() === undefined) fetchedProviders.value = cachedNow.providers
      void loadFromBackend()
    },
    { immediate: true },
  )

  const agents = computed(() => {
    const p = getPropsAgents()
    return p !== undefined ? p : fetchedAgents.value
  })

  /** 含 hidden / 分身等，供群组发言席解析展示名与头像 */
  const allAgents = computed(() => {
    const p = getPropsAgents()
    if (p !== undefined) return p
    return fetchedAgentsAll.value.length ? fetchedAgentsAll.value : fetchedAgents.value
  })

  const providers = computed(() => {
    const p = getPropsProviders()
    return p !== undefined ? p : fetchedProviders.value
  })

  return { agents, allAgents, providers }
}
