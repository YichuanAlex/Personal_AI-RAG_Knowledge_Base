<script setup lang="ts">
import { onMounted, ref } from 'vue'
import {
  SessionPageView,
  ZhDictionary,
  ensureSessionRestAuth,
  provideAgentrtSessionDirectory,
} from 'agentrt-chat'
import Sidebar from './components/Sidebar.vue'
import { useSessionList } from './composables/useSessionList'
import { useGroupList } from './composables/useGroupList'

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

// 解构到顶层，让 Vue 模板自动解包 ref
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

const { groups, startGroup } = useGroupList({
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
</script>

<template>
  <div class="app-page">
    <!-- 会话侧边栏 -->
    <Sidebar
      :sessions="filteredSessions"
      :current-session-id="sessionId"
      :search-query="searchQuery"
      :loading="loading"
      :collapsed="collapsed"
      :show-delete-confirm="showDeleteConfirm"
      :delete-target="deleteTarget"
      :deleting="!!deletingId"
      :groups="groups"
      @toggle-collapsed="toggleCollapsed"
      @create-session="createNewSession"
      @update:search-query="searchQuery = $event"
      @navigate="onSessionNavigate"
      @delete-session="requestDelete($event)"
      @cancel-delete="cancelDelete"
      @confirm-delete="confirmDelete"
      @start-group="startGroup"
    />

    <!-- 主内容区 -->
    <div class="app-page__main">
      <p v-if="setupError" class="app-page__error">{{ setupError }}</p>
      <p v-else-if="!sessionPageReady" class="app-page__error">准备会话数据…</p>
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
</template>

<style scoped>
.app-page {
  box-sizing: border-box;
  height: 100vh;
  width: 100vw;
  display: flex;
  flex-direction: row;
  overflow: hidden;
  background: var(--background-base, #fff);
  position: relative;
}

.app-page__main {
  flex: 1;
  min-width: 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  align-items: center;
}

.app-page__main > * {
  width: 100%;
  max-width: min(880px, 100%);
  box-sizing: border-box;
}

.app-page__error {
  margin: 0 12px 8px;
  padding: 8px 12px;
  border-radius: 8px;
  background: #fff2f0;
  color: #a61b1b;
  font-size: 13px;
}
</style>
