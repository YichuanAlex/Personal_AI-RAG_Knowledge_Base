<script setup lang="ts">
import { ref, onMounted, watch } from 'vue'
import {
  SessionPageView,
  ZhDictionary,
  ensureSessionRestAuth,
  provideAgentrtSessionDirectory,
} from 'agentrt-chat'
import { useAuthStore } from '@/stores/auth'
import { useShellStore, type Section } from '@/stores/shell'
import { C } from '@/theme/colors'
import { useSessionList } from '@/composables/useSessionList'

import Sidebar from './components/Sidebar.vue'
import LoginPage from './components/login/LoginPage.vue'
import ShellSidebar from './components/shell/ShellSidebar.vue'
import ShellRightSidebar from './components/shell/ShellRightSidebar.vue'

// Section page imports
import AgentHubPage from './components/agents/AgentHubPage.vue'
import SkillsPage from './components/skills/SkillsPage.vue'
import AutomationPage from './components/automation/AutomationPage.vue'
import MoreSection from './components/more/MoreSection.vue'

const authStore = useAuthStore()
const shellStore = useShellStore()

// Session/chat state (preserved from original)
const directory = ref('default')
const sessionId = ref<string | undefined>(undefined)
const sessionPageReady = ref(false)
const setupError = ref<string | null>(null)

provideAgentrtSessionDirectory(() => directory.value || undefined)

function navigateTo(path: string) {
  window.location.href = path
}

onMounted(() => {
  if (!directory.value) {
    setupError.value = '缺少工作区目录'
    return
  }
  sessionPageReady.value = true
})

// Session list (preserved from original)
const {
  filteredSessions,
  searchQuery,
  loading,
  collapsed,
  showDeleteConfirm,
  deleteTarget,
  deletingId,
  createNewSession,
  toggleCollapsed,
  requestDelete,
  cancelDelete,
  confirmDelete,
} = useSessionList({
  directory: () => directory.value,
  currentSessionId: () => sessionId.value,
  onNavigate: (id: string) => {
    sessionId.value = id
  },
})

async function onSessionCreated(newSessionId: string) {
  const dir = directory.value
  if (dir) {
    await ensureSessionRestAuth(newSessionId, dir)
  }
}

function onSessionNavigate(id: string) {
  sessionId.value = id
}

// Section switch transition
const showShell = ref(false)

onMounted(() => {
  // If already logged in (e.g. from desktop), show shell immediately
  if (authStore.loggedIn) {
    showShell.value = true
  }
})

// Watch auth state changes
watch(() => authStore.loggedIn, (val) => {
  if (val) {
    setTimeout(() => { showShell.value = true }, 100)
  } else {
    showShell.value = false
  }
})
</script>

<template>
  <div class="app-root">
    <!-- Login → Shell transition -->
    <Transition name="app-switch" mode="out-in">
      <!-- Login page -->
      <div v-if="!authStore.loggedIn" key="login" class="login-view">
        <LoginPage />
      </div>

      <!-- Main Shell -->
      <div v-else key="shell" class="shell-view">
        <div class="shell-container" :style="{ background: `radial-gradient(circle at top left, #F6F8F2 0%, ${C.appBg} 58%, #D7DDD4 100%)` }">
          <div class="shell-frame" :style="{ background: C.shell, borderColor: 'rgba(255,255,255,0.75)', boxShadow: C.shadow }">
            <!-- Layout: Sidebar | Content | RightSidebar -->
            <div class="shell-body">
              <ShellSidebar />
              <div class="shell-content">
                <Transition name="section-switch" mode="out-in">
                  <!-- Tasks section: mixed approach with agentrt-chat -->
                  <div v-if="shellStore.section === 'tasks'" key="tasks" class="section-page">
                    <div class="tasks-layout">
                      <Sidebar
                        :sessions="filteredSessions"
                        :current-session-id="sessionId"
                        :search-query="searchQuery"
                        :loading="loading"
                        :collapsed="collapsed"
                        :show-delete-confirm="showDeleteConfirm"
                        :delete-target="deleteTarget"
                        :deleting="!!deletingId"
                        @toggle-collapsed="toggleCollapsed"
                        @create-session="createNewSession"
                        @update:search-query="searchQuery = $event"
                        @navigate="onSessionNavigate"
                        @delete-session="requestDelete($event)"
                        @cancel-delete="cancelDelete"
                        @confirm-delete="confirmDelete"
                      />
                      <div class="tasks-main">
                        <p v-if="setupError" class="tasks-error" :style="{ background: '#fff2f0', color: '#a61b1b' }">{{ setupError }}</p>
                        <p v-else-if="!sessionPageReady" class="tasks-error" :style="{ background: '#fff2f0', color: '#a61b1b' }">准备会话数据…</p>
                        <SessionPageView
                          v-else
                          :directory="directory"
                          :session-id="sessionId"
                          api-base="/agentrt"
                          :navigate="navigateTo"
                          :show-title-bar="true"
                          :show-content-area="true"
                          :show-prompt-bar="true"
                          :show-turn-actions="false"
                          show-skill-picker
                          show-connector-picker
                          show-datasource-picker
                          :i18n-dict="ZhDictionary"
                          placeholder="随便问点什么..."
                          bot-name="灵犀助手"
                          :on-session-created="onSessionCreated"
                        />
                      </div>
                    </div>
                  </div>

                  <!-- Agent Hub -->
                  <div v-else-if="shellStore.section === 'agents'" key="agents" class="section-page">
                    <AgentHubPage />
                  </div>

                  <!-- Skills -->
                  <div v-else-if="shellStore.section === 'skills'" key="skills" class="section-page">
                    <SkillsPage />
                  </div>

                  <!-- Automation -->
                  <div v-else-if="shellStore.section === 'automation'" key="automation" class="section-page">
                    <AutomationPage />
                  </div>

                  <!-- More -->
                  <div v-else-if="shellStore.section === 'more'" key="more" class="section-page">
                    <MoreSection />
                  </div>
                </Transition>
              </div>
              <!-- Right sidebar only on tasks section -->
              <ShellRightSidebar v-if="shellStore.section === 'tasks'" />
            </div>
          </div>
        </div>
      </div>
    </Transition>
  </div>
</template>

<style scoped>
.app-root {
  height: 100vh;
  width: 100vw;
  overflow: hidden;
}

.login-view {
  height: 100%;
  width: 100%;
}

.shell-view {
  height: 100%;
  width: 100%;
}

.shell-container {
  display: flex;
  height: 100%;
  width: 100%;
  align-items: center;
  justify-content: center;
  padding: 20px;
}

.shell-frame {
  display: flex;
  flex-direction: column;
  height: 92vh;
  width: 100%;
  max-width: 1480px;
  overflow: hidden;
  border-radius: 30px;
  border: 1px solid rgba(255,255,255,0.75);
}

.shell-body {
  display: flex;
  flex: 1;
  min-height: 0;
}

.shell-content {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-width: 0;
  min-height: 0;
}

.section-page {
  display: flex;
  min-height: 0;
  flex: 1;
}

.tasks-layout {
  display: flex;
  width: 100%;
  height: 100%;
}

.tasks-main {
  flex: 1;
  min-width: 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  align-items: center;
}

.tasks-main > * {
  width: 100%;
  max-width: min(880px, 100%);
  box-sizing: border-box;
}

.tasks-error {
  margin: 0 12px 8px;
  padding: 8px 12px;
  border-radius: 8px;
  font-size: 13px;
}

/* App switch animation */
.app-switch-enter-active {
  transition: opacity 0.35s cubic-bezier(0.16, 1, 0.3, 1),
              transform 0.35s cubic-bezier(0.16, 1, 0.3, 1);
}
.app-switch-leave-active {
  transition: opacity 0.2s ease-in;
}
.app-switch-enter-from {
  opacity: 0;
  transform: scale(1.01);
}
.app-switch-leave-to {
  opacity: 0;
}

/* Section switch animation */
.section-switch-enter-active {
  transition: opacity 0.18s ease-out, transform 0.18s ease-out;
}
.section-switch-leave-active {
  transition: opacity 0.15s ease-in, transform 0.15s ease-in;
}
.section-switch-enter-from {
  opacity: 0;
  transform: translateX(8px);
}
.section-switch-leave-to {
  opacity: 0;
  transform: translateX(-8px);
}
</style>
