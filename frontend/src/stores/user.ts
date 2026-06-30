import { defineStore } from 'pinia'
import { ref } from 'vue'
import { registerGitDspaceUser as apiRegisterGitDspaceUser } from '@/api/gitDspaceApi'

const USER_ID_STORAGE_KEY = 'lx-user-id'
const USER_CODE_STORAGE_KEY = 'lx-user-code'

function readDefaultUserId(): string {
  const fromEnv = import.meta.env.VITE_DEFAULT_USER_ID
  if (typeof fromEnv === 'string' && fromEnv.trim()) {
    return fromEnv.trim()
  }
  return '1776648119377593'
}

function readDefaultUserCode(): string {
  const fromEnv = import.meta.env.VITE_DEFAULT_USER_CODE
  if (typeof fromEnv === 'string' && fromEnv.trim()) {
    return fromEnv.trim()
  }
  return 'admin'
}

/** 当前登录用户 — Session、记忆、Git doppel 仓等模块共用 */
export const useUserStore = defineStore('user', () => {
  const userId = ref('')
  const userCode = ref('')
  const initialized = ref(false)

  function init() {
    if (initialized.value && userId.value && userCode.value) {
      return { userId: userId.value, userCode: userCode.value }
    }

    let id = readDefaultUserId()
    let code = readDefaultUserCode()
    try {
      const savedId = localStorage.getItem(USER_ID_STORAGE_KEY)
      if (savedId && savedId.trim()) {
        id = savedId.trim()
      } else {
        localStorage.setItem(USER_ID_STORAGE_KEY, id)
      }

      const savedCode = localStorage.getItem(USER_CODE_STORAGE_KEY)
      if (savedCode && savedCode.trim()) {
        code = savedCode.trim()
      } else {
        localStorage.setItem(USER_CODE_STORAGE_KEY, code)
      }
    } catch {
      /* ignore */
    }

    userId.value = id
    userCode.value = code
    initialized.value = true
    return { userId: id, userCode: code }
  }

  function setUserId(id: string) {
    const trimmed = id.trim()
    if (!trimmed) return
    userId.value = trimmed
    initialized.value = true
    try {
      localStorage.setItem(USER_ID_STORAGE_KEY, trimmed)
    } catch {
      /* ignore */
    }
  }

  function setUserCode(code: string) {
    const trimmed = code.trim()
    if (!trimmed) return
    const changed = trimmed !== userCode.value
    userCode.value = trimmed
    initialized.value = true
    try {
      localStorage.setItem(USER_CODE_STORAGE_KEY, trimmed)
    } catch {
      /* ignore */
    }
    if (changed) {
      void registerGitDspaceUser()
    }
  }

  /** 确保已初始化并返回 userId */
  function requireUserId(): string {
    return init().userId
  }

  /** 确保已初始化并返回 userCode */
  function requireUserCode(): string {
    return init().userCode
  }

  /**
   * 向后端注册 userCode，触发 doppel 仓首次 clone/pull。
   * 应用初始化与未来真实登录成功后调用。
   */
  async function registerGitDspaceUser() {
    const code = requireUserCode()
    return apiRegisterGitDspaceUser(code, requireUserId())
  }

  return {
    userId,
    userCode,
    initialized,
    init,
    setUserId,
    setUserCode,
    requireUserId,
    requireUserCode,
    registerGitDspaceUser,
  }
})
