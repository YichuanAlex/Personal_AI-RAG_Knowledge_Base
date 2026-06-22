<template>
  <div class="test-page">
    <!-- 会话侧边栏 -->
    <Sidebar
      :sessions="sessionList.filteredSessions.value"
      :current-session-id="currentSessionId"
      :search-query="sessionList.searchQuery.value"
      :loading="sessionList.loading.value"
      :collapsed="sessionList.collapsed.value"
      :show-delete-confirm="sessionList.showDeleteConfirm.value"
      :delete-target="sessionList.deleteTarget.value"
      :deleting="!!sessionList.deletingId.value"
      @toggle-collapsed="sessionList.toggleCollapsed"
      @create-session="sessionList.createNewSession"
      @update:search-query="sessionList.searchQuery.value = $event"
      @navigate="sessionList.navigateToSession($event)"
      @delete-session="sessionList.requestDelete($event)"
      :on-rename-session="(session, title) => sessionList.renameSession(session.id, title)"
      @cancel-delete="sessionList.cancelDelete"
      @confirm-delete="sessionList.confirmDelete"
    />

    <!-- 主内容区：嵌入 SessionPageView（内部构建 deps/state/handlers + SSE） -->
    <div class="test-page__main">
      <p v-if="setupError" class="test-page__error">{{ setupError }}</p>
      <p v-else-if="!sessionPageReady" class="test-page__error">准备会话数据…</p>
      <!-- reasoning-display="inline" 可切换为时间线平铺推理过程展示 -->
      <SessionPageView
        v-else
        :directory="directory"
        :session-id="sessionId"
        api-base="/agentrt"
        :navigate="navigateTo"
        :new-session-view="WelcomeView"
        :show-title-bar="true"
        :show-content-area="true"
        :show-prompt-bar="true"
        :show-turn-actions="false"
        show-skill-picker
        show-connector-picker
        show-datasource-picker
        user-id="1776648119377593"
        placeholder="随便问点什么..."
        :on-session-created="onSessionCreated"
      />
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, shallowRef } from "vue"
import type { AppInitialDetect } from "../src/session/types"
import { SessionRouter } from "../src/session/SessionRouter"
import { SessionCreator } from "../src/session/SessionCreator"
import { provideAgentrtSessionDirectory } from "../src/session/AgentrtSessionDirectory"
import { getSessionDirectoryFromEnv } from "../src/session/SessionEnv"
import { parseAgentrtSessionPath } from "../src/runtime/paths/SessionPathUtils"
import SessionPageView from "../src/embedded/SessionPageView.vue"
import WelcomeView from "./welcome/WelcomeView.vue"
import { useSessionList } from "./sidebar/useSidebar"
import Sidebar from "./sidebar/Sidebar.vue"
import { ensureSessionRestAuth } from "../src/session/restAuthInject"
import "../src/runtime/theme/styles/ui-session.css"
import "./app.css"
import "./sidebar/sidebar.css"

/** 与 window 同步；挂载时再读一次并监听 popstate，避免极早期与浏览器后退时不一致 */
const routeDetect = shallowRef<AppInitialDetect>(SessionRouter.detectInitialMode())

function syncRouteDetectFromWindow() {
  routeDetect.value = SessionRouter.detectInitialMode()
}

function sessionDir(detect: AppInitialDetect): string {
  void detect
  return getSessionDirectoryFromEnv() ?? "chatmsg-test"
}

const directory = computed(() => sessionDir(routeDetect.value))
const sessionId = computed(() => {
  const sid = routeDetect.value.sessionId
  return sid !== "new" ? sid : undefined
})

provideAgentrtSessionDirectory(() => directory.value || undefined)

function navigateTo(path: string) {
  window.location.href = path
}

const setupError = ref<string | null>(null)
const sessionPageReady = ref(false)

onMounted(async () => {
  if (typeof window !== "undefined") {
    const parsed = parseAgentrtSessionPath(window.location.pathname)
    if (parsed) {
      const canonicalPath = parsed.route === "mainapp"
        ? `/mainapp/${parsed.sessionId}`.replace(/\/+$/, "")
        : parsed.sessionId
          ? `/session/${parsed.sessionId}`
          : "/session"
      if (window.location.pathname !== canonicalPath) {
        window.history.replaceState({}, "", canonicalPath)
      }
    }
  }
  syncRouteDetectFromWindow()
  window.addEventListener("popstate", syncRouteDetectFromWindow)

  const initial = routeDetect.value
  if (initial.mode === "agentrt" && initial.sessionId === "new") {
    const sk = ref("")
    await SessionCreator.runIfNewRoute(
      initial,
      true,
      directory.value,
      ref(null),
      sk,
      (c) => SessionCreator.replaceUrlAfterCreate(c.id),
      () => {
        setupError.value = "创建会话失败"
      },
    )
    if (setupError.value) return
  }

  if (!directory.value) {
    setupError.value = "缺少工作区目录"
    return
  }

  sessionPageReady.value = true
})

onBeforeUnmount(() => {
  window.removeEventListener("popstate", syncRouteDetectFromWindow)
})

const currentSessionId = computed(() => sessionId.value)

const sessionList = useSessionList({
  directory: () => directory.value,
  currentSessionId: () => sessionId.value,
  isAgentrtMode: () => true,
  onNavigate: (path: string) => {
    window.location.href = path
  },
})

async function onSessionCreated(newSessionId: string) {
  const dir = directory.value
  if (dir) {
    await ensureSessionRestAuth(newSessionId, dir)
  }
}
</script>

<script lang="ts">
export default { name: "App" }
</script>
