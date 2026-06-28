import { defineStore } from 'pinia'
import { ref, watch } from 'vue'

/** 单个模型配置 */
export interface ModelConfig {
  /** 前端本地标识 */
  id: string
  /** 可选展示名（便于区分多个配置） */
  name: string
  apiKey: string
  baseUrl: string
  modelId: string
}

/** 用户配置 */
export interface UserProfile {
  email: string
  tfsToken: string
}

const MODELS_LS_KEY = 'lx-settings-models'
const USER_LS_KEY = 'lx-settings-user'

function loadModels(): ModelConfig[] {
  try {
    const raw = localStorage.getItem(MODELS_LS_KEY)
    if (!raw) return []
    const arr = JSON.parse(raw)
    if (Array.isArray(arr)) return arr as ModelConfig[]
  } catch { /* ignore */ }
  return []
}

function loadUser(): UserProfile {
  try {
    const raw = localStorage.getItem(USER_LS_KEY)
    if (raw) {
      const obj = JSON.parse(raw)
      return {
        email: typeof obj.email === 'string' ? obj.email : '',
        tfsToken: typeof obj.tfsToken === 'string' ? obj.tfsToken : '',
      }
    }
  } catch { /* ignore */ }
  return { email: '', tfsToken: '' }
}

function genId(): string {
  return Date.now().toString(36) + Math.random().toString(36).slice(2, 6)
}

/** 系统设置：默认工作空间走 workspaceStore；模型/用户配置本期仅前端持久化 */
export const useSettingsStore = defineStore('settings', () => {
  const models = ref<ModelConfig[]>(loadModels())
  const user = ref<UserProfile>(loadUser())

  function persistModels() {
    try {
      localStorage.setItem(MODELS_LS_KEY, JSON.stringify(models.value))
    } catch { /* ignore */ }
  }
  function persistUser() {
    try {
      localStorage.setItem(USER_LS_KEY, JSON.stringify(user.value))
    } catch { /* ignore */ }
  }

  watch(models, persistModels, { deep: true })
  watch(user, persistUser, { deep: true })

  function addModel(): ModelConfig {
    const m: ModelConfig = { id: genId(), name: '', apiKey: '', baseUrl: '', modelId: '' }
    models.value.push(m)
    return m
  }

  function removeModel(id: string) {
    models.value = models.value.filter((m) => m.id !== id)
  }

  function setUserProfile(patch: Partial<UserProfile>) {
    user.value = { ...user.value, ...patch }
  }

  return {
    models,
    user,
    addModel,
    removeModel,
    setUserProfile,
  }
})
