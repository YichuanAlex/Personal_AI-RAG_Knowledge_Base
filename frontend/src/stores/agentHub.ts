import { defineStore } from 'pinia'
import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import {
  type AgentCardData,
  type LocalItem,
  fetchCenterAgents,
  fetchCenterAvatars,
  fetchLocalList,
  syncAgent,
  syncAvatar,
} from '@/api/agentHubApi'
import { useUserStore } from '@/stores/user'

export type HubTab = 'center' | 'local'

/** 智能体中心 — 中心页签 + 本地页签数据 */
export const useAgentHubStore = defineStore('agentHub', () => {
  const centerAgents = ref<AgentCardData[]>([])
  const centerAvatars = ref<AgentCardData[]>([])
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
      const [agents, avatars] = await Promise.all([
        fetchCenterAgents(),
        fetchCenterAvatars(),
      ])
      centerAgents.value = agents.map((a) => ({ ...a, synced: false }))
      centerAvatars.value = avatars.map((a) => ({ ...a, synced: false }))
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

  /** 召唤：把中心 agent/avatar 文件迁移到本地 dgspace（不标记已同步，可反复召唤）。成功返回 true。 */
  async function summonOne(card: AgentCardData): Promise<boolean> {
    syncingId.value = card.id
    try {
      const result =
        card.kind === 'avatar'
          ? await syncAvatar(card, userCode())
          : await syncAgent(card)
      return result.synced
    } catch (e: any) {
      ElMessage.error(e?.message || '召唤失败')
      return false
    } finally {
      syncingId.value = null
    }
  }

  /** 把 LocalItem 转成本地页签卡片（排除从中心召唤过来的，本地页签只展示本地创建） */
  function localCards(): AgentCardData[] {
    return localList.value
      .filter((item) => !item.syncedFromCenter)
      .map((item) => ({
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
    localList,
    loading,
    syncingId,
    error,
    loadCenter,
    loadLocal,
    summonOne,
    localCards,
  }
})
