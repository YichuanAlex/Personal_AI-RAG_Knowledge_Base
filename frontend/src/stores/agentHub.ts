import { defineStore } from 'pinia'
import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import {
  type AgentCardData,
  type LocalItem,
  fetchCenterCatalog,
  fetchLocalList,
  syncAgent,
  syncAvatar,
  gitPull,
} from '@/api/agentHubApi'
import { useUserStore } from '@/stores/user'

export type HubTab = 'center' | 'local'
export type SummonPhase = 'idle' | 'pulling' | 'copying' | 'reloading' | 'done' | 'failed'

/** 智能体中心 — 中心页签 + 本地页签数据 */
export const useAgentHubStore = defineStore('agentHub', () => {
  const centerAgents = ref<AgentCardData[]>([])
  const centerAvatars = ref<AgentCardData[]>([])
  const localList = ref<LocalItem[]>([])
  const loading = ref(false)
  const syncingId = ref<string | null>(null)
  const error = ref<string | null>(null)

  /** 召唤进度状态 */
  const summonPhase = ref<SummonPhase>('idle')
  /** 当前正在召唤的卡片 */
  const summoningCard = ref<AgentCardData | null>(null)

  function userCode(): string {
    return useUserStore().requireUserCode()
  }

  async function loadCenter() {
    loading.value = true
    error.value = null
    try {
      const { agents, avatars } = await fetchCenterCatalog()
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

  /** 召唤：分步执行 git pull → 复制文件 → reload，暴露各阶段状态供进度条展示。 */
  async function summonOne(card: AgentCardData): Promise<boolean> {
    summoningCard.value = card
    syncingId.value = card.id
    summonPhase.value = 'pulling'
    try {
      // 步骤1: git pull — 拉取最新远程仓库到 git_dspace
      await gitPull(card.kind === 'avatar' ? 'all' : 'platform', card.kind === 'avatar' ? userCode() : undefined)

      // 步骤2: 复制文件到 dgspace（后端 syncAgent/syncAvatar 一次性完成复制+reload）
      summonPhase.value = 'copying'
      const result =
        card.kind === 'avatar'
          ? await syncAvatar(card, userCode(), useUserStore().requireUserId())
          : await syncAgent(card)

      if (!result.synced) {
        summonPhase.value = 'failed'
        return false
      }

      // 步骤3: reload — 后端已内置 triggerDgspaceReload，前端只做状态展示
      summonPhase.value = 'reloading'
      await new Promise(r => setTimeout(r, 500))
      summonPhase.value = 'done'
      return true
    } catch (e: any) {
      summonPhase.value = 'failed'
      ElMessage.error(e?.message || '召唤失败')
      return false
    } finally {
      syncingId.value = null
    }
  }

  /** 重置召唤状态（由 AgentHubPage 在跳转后/失败时调用）。 */
  function resetSummonState() {
    summonPhase.value = 'idle'
    summoningCard.value = null
  }

  /** 把 LocalItem 转成本地页签卡片（排除从中心召唤过来的，本地页签只展示本地创建） */
  function localCards(): AgentCardData[] {
    return localList.value
      .filter((item) => !item.syncedFromCenter)
      .map((item) => ({
        id: item.id,
        code: item.id,
        resourceId: item.kind === 'avatar'
          ? (item.instanceId?.trim() || item.id)
          : item.id,
        name: item.name,
        description: item.description ?? '',
        kind: item.kind,
        source: 'local' as const,
        syncedFromCenter: item.syncedFromCenter,
        sourceHint: '本地创建',
      }))
  }

  return {
    centerAgents,
    centerAvatars,
    localList,
    loading,
    syncingId,
    error,
    summonPhase,
    summoningCard,
    loadCenter,
    loadLocal,
    summonOne,
    resetSummonState,
    localCards,
  }
})
