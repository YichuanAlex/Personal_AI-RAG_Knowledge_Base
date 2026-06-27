<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { provideAgentrtSessionDirectory } from 'agentrt-chat'
import ShellSidebar from '@/components/shell/ShellSidebar.vue'
import ShellRightSidebar from '@/components/shell/ShellRightSidebar.vue'
import { useActiveSessionId, useSessionViewDirectory } from '@/composables/useActiveSessionId'
import { useWorkspaceStore } from '@/stores/workspace'
import { useSessionRuntimeStore } from '@/stores/sessionRuntime'
import { useUserStore } from '@/stores/user'
import { useRightWorkspaceStore } from '@/stores/rightWorkspace'

const workspaceStore = useWorkspaceStore()
const runtimeStore = useSessionRuntimeStore()
const userStore = useUserStore()
const rightWorkspaceStore = useRightWorkspaceStore()
const route = useRoute()
const activeSessionId = useActiveSessionId()
const viewDirectory = useSessionViewDirectory()

/** 仅任务/会话页且有面板打开时展示右侧工作空间 */
const showRightWorkspace = computed(
  () => route.path.startsWith('/session') && rightWorkspaceStore.hasPanels,
)

userStore.init()

const directory = ref(workspaceStore.activeWorkspace || workspaceStore.defaultWorkspace)
provideAgentrtSessionDirectory(() => directory.value || undefined)

const watchedDirectories = computed(() => {
  const dirs = new Set<string>([workspaceStore.defaultWorkspace])
  for (const ws of workspaceStore.workspaces) dirs.add(ws.directory)
  if (workspaceStore.activeWorkspace) dirs.add(workspaceStore.activeWorkspace)
  return [...dirs]
})

let statusPollTimer: ReturnType<typeof setInterval> | undefined

function pollSessionStatuses() {
  void runtimeStore.refreshAllStatuses(
    watchedDirectories.value,
    viewDirectory.value,
    activeSessionId.value,
  )
}

onMounted(() => {
  void userStore.registerGitDspaceUser().catch((e) => {
    console.warn('Git dspace user register failed:', e)
  })
  pollSessionStatuses()
  statusPollTimer = setInterval(pollSessionStatuses, 5000)
})

watch(
  () => [activeSessionId.value, viewDirectory.value] as const,
  () => {
    pollSessionStatuses()
  },
)

onBeforeUnmount(() => {
  if (statusPollTimer) clearInterval(statusPollTimer)
})
</script>

<template>
  <div class="app-root">
    <div class="shell-container">
      <div class="shell-frame">
        <div class="shell-body">
          <ShellSidebar />
          <div class="shell-content">
            <RouterView v-slot="{ Component, route }">
              <Transition name="section-switch" mode="out-in">
                <div :key="route.fullPath" class="section-page">
                  <component :is="Component" />
                </div>
              </Transition>
            </RouterView>
          </div>
          <ShellRightSidebar v-if="showRightWorkspace" />
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.app-root {
  height: 100dvh;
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
  flex-direction: column;
  flex: 1;
  min-height: 0;
  width: 100%;
  height: 100%;
  overflow: hidden;
  background: var(--lx-main-bg);
  --background-base: var(--lx-main-bg);
  --background-weak: var(--lx-main-bg);
  --background-strong: var(--lx-panel);
  --background-stronger: var(--lx-panel);
}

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
