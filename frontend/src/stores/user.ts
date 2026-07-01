import { defineStore } from 'pinia'
import { ref } from 'vue'
import { getAuthMe, postAuthLogin, postAuthLogout } from '@/api/authApi'
import { registerGitDspaceUser as apiRegisterGitDspaceUser } from '@/api/gitDspaceApi'
import type { AuthUserProfile } from '@/types/auth'

const USER_ID_STORAGE_KEY = 'lx-user-id'
const USER_CODE_STORAGE_KEY = 'lx-user-code'
const AUTH_PROFILE_KEY = 'lx-auth-profile'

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
  const loggedIn = ref(false)
  const guest = ref(true)
  const displayName = ref('')
  const profile = ref<AuthUserProfile | null>(null)
  const initialized = ref(false)

  function applyProfile(p: AuthUserProfile) {
    setUserId(p.userId)
    setUserCode(p.userCode)
    displayName.value = p.displayName || p.username || p.userCode
    profile.value = p
    try {
      localStorage.setItem(AUTH_PROFILE_KEY, JSON.stringify(p))
    } catch {
      /* ignore */
    }
  }

  function init() {
    if (initialized.value && userId.value && userCode.value) {
      return { userId: userId.value, userCode: userCode.value }
    }

    let id = readDefaultUserId()
    let code = readDefaultUserCode()
    try {
      const savedProfile = localStorage.getItem(AUTH_PROFILE_KEY)
      if (savedProfile) {
        const parsed = JSON.parse(savedProfile) as AuthUserProfile
        if (parsed?.userId && parsed?.userCode) {
          applyProfile(parsed)
          initialized.value = true
          return { userId: parsed.userId, userCode: parsed.userCode }
        }
      }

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
    displayName.value = guest.value ? '访客' : displayName.value
    initialized.value = true
    return { userId: id, userCode: code }
  }

  async function fetchMe() {
    try {
      const me = await getAuthMe()
      loggedIn.value = me.loggedIn
      guest.value = me.guest
      applyProfile(me.profile)
      initialized.value = true
      if (me.loggedIn) {
        await registerGitDspaceUser()
      }
      return me
    } catch {
      return init()
    }
  }

  async function applyLogin(username: string, password: string) {
    const p = await postAuthLogin(username, password)
    loggedIn.value = true
    guest.value = false
    applyProfile(p)
    initialized.value = true
    await registerGitDspaceUser()
    return p
  }

  async function logout() {
    try {
      await postAuthLogout()
    } catch {
      /* ignore */
    }
    loggedIn.value = false
    guest.value = true
    profile.value = null
    try {
      localStorage.removeItem(AUTH_PROFILE_KEY)
    } catch {
      /* ignore */
    }
    await fetchMe()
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
    if (changed && loggedIn.value) {
      void registerGitDspaceUser()
    }
  }

  function requireUserId(): string {
    return init().userId
  }

  function requireUserCode(): string {
    return init().userCode
  }

  async function registerGitDspaceUser() {
    const code = requireUserCode()
    return apiRegisterGitDspaceUser(code, requireUserId())
  }

  return {
    userId,
    userCode,
    loggedIn,
    guest,
    displayName,
    profile,
    initialized,
    init,
    fetchMe,
    applyLogin,
    logout,
    setUserId,
    setUserCode,
    requireUserId,
    requireUserCode,
    registerGitDspaceUser,
  }
})
