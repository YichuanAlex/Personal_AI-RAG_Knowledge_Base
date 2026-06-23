<script setup lang="ts">
import { ref, onMounted } from 'vue'
import {
  SessionPageView,
  ZhDictionary,
  ensureSessionRestAuth,
  provideAgentrtSessionDirectory,
} from 'agentrt-chat'
import { useShellStore } from '@/stores/shell'

import ShellSidebar from './components/shell/ShellSidebar.vue'
import ShellRightSidebar from './components/shell/ShellRightSidebar.vue'

// Section page imports
import AgentHubPage from './components/agents/AgentHubPage.vue'
import SkillsPage from './components/skills/SkillsPage.vue'
import AutomationPage from './components/automation/AutomationPage.vue'
import MoreSection from './components/more/MoreSection.vue'

const shellStore = useShellStore()

// Session/chat state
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

async function onSessionCreated(newSessionId: string) {
  const dir = directory.value
  if (dir) {
    await ensureSessionRestAuth(newSessionId, dir)
  }
}
</script>

<template>
  <div class="app-root">
    <div class="shell-container">
      <div class="shell-frame">
        <div class="shell-body">
          <ShellSidebar />
          <div class="shell-content">
            <Transition name="section-switch" mode="out-in">
              <!-- Tasks: 只保留 chat 部分 -->
              <div v-if="shellStore.section === 'tasks'" key="tasks" class="section-page">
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

              <div v-else-if="shellStore.section === 'agents'" key="agents" class="section-page">
                <AgentHubPage />
              </div>

              <div v-else-if="shellStore.section === 'skills'" key="skills" class="section-page">
                <SkillsPage />
              </div>

              <div v-else-if="shellStore.section === 'automation'" key="automation" class="section-page">
                <AutomationPage />
              </div>

              <div v-else-if="shellStore.section === 'more'" key="more" class="section-page">
                <MoreSection />
              </div>
            </Transition>
          </div>
          <ShellRightSidebar v-if="shellStore.section === 'tasks'" />
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.app-root {
  height: 100vh;
  width: 100vw;
  overflow: hidden;
}

.shell-container {
  display: flex;
  height: 100%;
  width: 100%;
}

.shell-frame {
  display: flex;
  flex-direction: column;
  height: 100%;
  width: 100%;
  overflow: hidden;
}

.shell-body {
  display: flex;
  flex: 1;
  min-height: 0;
}

.shell-content {
  display: flex;
  flex: 1;
  min-width: 0;
  min-height: 0;
  overflow: hidden;
}

.section-page {
  display: flex;
  flex: 1;
  min-height: 0;
  width: 100%;
  height: 100%;
  overflow: hidden;
}

.tasks-error {
  margin: 0 12px 8px;
  padding: 8px 12px;
  border-radius: 8px;
  font-size: 13px;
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
