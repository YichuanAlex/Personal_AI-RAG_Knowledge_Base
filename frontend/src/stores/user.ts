import { defineStore } from 'pinia'
import { ref } from 'vue'

const STORAGE_KEY = 'lx-user-id'

function readDefaultUserId(): string {
  const fromEnv = import.meta.env.VITE_DEFAULT_USER_ID
  if (typeof fromEnv === 'string' && fromEnv.trim()) {
    return fromEnv.trim()
  }
  return '1776648119377593'
}

/** 当前登录用户 ID — Session、记忆等模块共用 */
export const useUserStore = defineStore('user', () => {
  const userId = ref('')
  const initialized = ref(false)

  function init() {
    if (initialized.value && userId.value) {
      return userId.value
    }
    let id = readDefaultUserId()
    try {
      const saved = localStorage.getItem(STORAGE_KEY)
      if (saved && saved.trim()) {
        id = saved.trim()
      } else {
        localStorage.setItem(STORAGE_KEY, id)
      }
    } catch {
      /* ignore */
    }
    userId.value = id
    initialized.value = true
    return id
  }

  function setUserId(id: string) {
    const trimmed = id.trim()
    if (!trimmed) return
    userId.value = trimmed
    initialized.value = true
    try {
      localStorage.setItem(STORAGE_KEY, trimmed)
    } catch {
      /* ignore */
    }
  }

  /** 确保已初始化并返回 userId */
  function requireUserId(): string {
    return init()
  }

  return {
    userId,
    initialized,
    init,
    setUserId,
    requireUserId,
  }
})
