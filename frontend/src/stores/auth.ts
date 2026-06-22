import { defineStore } from 'pinia'
import { ref } from 'vue'

export const useAuthStore = defineStore('auth', () => {
  const loggedIn = ref(false)
  const username = ref('')
  const displayName = ref('')

  function login(user: string) {
    loggedIn.value = true
    username.value = user
    displayName.value = user
  }

  function logout() {
    loggedIn.value = false
    username.value = ''
    displayName.value = ''
  }

  return { loggedIn, username, displayName, login, logout }
})
