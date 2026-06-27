import { defineStore } from 'pinia'
import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import {
  type AgentCardData,
  type LocalItem,
  type SyncedCodes,
  fetchCenterAgents,
  fetchCenterAvatars,
  fetchLocalList,
  fetchSyncedCodes,
  syncAgent,
  syncAvatar,
} from '@/api/agentHubApi'
import { useUserStore } from '@/stores/user'

export type HubTab = 'center' | 'local'

/** 智能体中心 — 中心页签 + 本地页签数据 */
export const useAgentHubStore = defineStore('agentHub', () => {
  const centerAgents = ref<AgentCardData[]>([])
  const centerAvatars = ref<AgentCardData[]>([])
  const syncedCodes = ref<SyncedCodes>({ codes: [], avatarCodes: [] })
  const localList = ref<LocalItem[]>([])
  const loading = ref(false)
  const syncingId = ref<string | null>(null)
  const error = ref<string | null>(null)

  function userCode(): string {
    return useUserStore().requireUserCode()
  }

  async function loadCenter() {
    loading.value = true
    error.value = null
    try {
      const [agents, avatars, synced] = await Promise.all([
        fetchCenterAgents(),
        fetchCenterAvatars(),
        fetchSyncedCodes(userCode()),
      ])
      centerAgents.value = agents.map((a) => ({
        ...a,
        synced: synced.codes.includes(a.id),
      }))
      centerAvatars.value = avatars.map((a) => ({
        ...a,
        synced: synced.avatarCodes.includes(a.id),
      }))
      syncedCodes.value = synced
    } catch (e: any) {
      ElMessage.error(e?.message || '加载中心数据失败')
    } finally {
      loading.value = false
    }
  }

  async function loadLocal() {
    loading.value = true
    error.value = null
    try {
      localList.value = await fetchLocalList(userCode())
    } catch (e: any) {
      ElMessage.error(e?.message || '加载本地数据失败')
    } finally {
      loading.value = false
    }
  }

  async function syncOne(card: AgentCardData): Promise<boolean> {
    syncingId.value = card.id
    try {
      const result =
        card.kind === 'avatar'
          ? await syncAvatar(card, userCode())
          : await syncAgent(card)
      if (result.synced) {
        // 刷新已同步集合
        syncedCodes.value = await fetchSyncedCodes(userCode())
        if (card.kind === 'agent') {
          centerAgents.value = centerAgents.value.map((a) =>
            a.id === card.id ? { ...a, synced: true } : a,
          )
        } else {
          centerAvatars.value = centerAvatars.value.map((a) =>
            a.id === card.id ? { ...a, synced: true } : a,
          )
        }
      }
      return result.synced
    } catch (e: any) {
      ElMessage.error(e?.message || '同步失败')
      return false
    } finally {
      syncingId.value = null
    }
  }

  /** 把 LocalItem 转成本地页签卡片 */
  function localCards(): AgentCardData[] {
    return localList.value.map((item) => ({
      id: item.id,
      name: item.name,
      description: item.description ?? '',
      kind: item.kind,
      source: 'local',
      syncedFromCenter: item.syncedFromCenter,
      tags: [],
    }))
  }

  return {
    centerAgents,
    centerAvatars,
    syncedCodes,
    localList,
    loading,
    syncingId,
    error,
    loadCenter,
    loadLocal,
    syncOne,
    localCards,
  }
})
