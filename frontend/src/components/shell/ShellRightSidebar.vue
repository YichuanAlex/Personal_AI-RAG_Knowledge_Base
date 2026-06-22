<script setup lang="ts">
import { ref, computed } from 'vue'
import {
  ChevronDown,
  ChevronRight,
  Check,
  Clock3,
  Sparkles,
  Bot,
  User,
  Database,
  FileText,
  Image,
  FolderOpen,
} from 'lucide-vue-next'
import { useShellStore } from '@/stores/shell'
import { THREADS, FILES, MEMORIES, EXECUTION_LOGS, PARTICIPANTS } from '@/mock/data'
import { C } from '@/theme/colors'

const store = useShellStore()

const expandedSections = ref({
  artifacts: true,
  references: false,
  logs: false,
  participants: false,
})

function toggleSection(section: keyof typeof expandedSections.value) {
  expandedSections.value[section] = !expandedSections.value[section]
}

const thread = computed(() =>
  THREADS.find((item) => item.id === store.activeThread) ?? THREADS[0],
)

// Resolve file icons
const fileIconMap: Record<string, ReturnType<typeof FileText>> = {
  FileText, Image, FolderOpen,
}
function resolveFileIcon(iconName: string) {
  return fileIconMap[iconName] ?? FileText
}

// Resolve participant icons
function resolveParticipantIcon(kind: string) {
  if (kind === 'assistant') return Sparkles
  if (kind === 'agent') return Bot
  return User
}

const sidebarStyle = computed(() => ({
  width: store.isRightSidebarOpen ? 280 : 0,
  opacity: store.isRightSidebarOpen ? 1 : 0,
  borderColor: store.isRightSidebarOpen ? C.border : 'transparent',
  background: C.sidebar,
}))
</script>

<template>
  <div
    class="shell-right-sidebar"
    :class="{ 'shell-right-sidebar--collapsed': !store.isRightSidebarOpen }"
    :style="sidebarStyle"
  >
    <div class="shell-right-sidebar-inner">
      <!-- Header -->
      <div class="sidebar-header">
        <span v-if="store.isRightSidebarOpen" class="sidebar-title" :style="{ color: C.text }">
          工作空间
        </span>
      </div>

      <!-- Thread info -->
      <div v-if="store.isRightSidebarOpen" class="scroll-area">
        <div class="thread-info">
          <h3 class="thread-title" :style="{ color: C.text }">{{ thread.title }}</h3>
          <p class="thread-subtitle" :style="{ color: C.textMute }">
            当前任务现场 · 刚刚更新
          </p>
        </div>

        <div class="sections-list">
          <!-- Artifacts -->
          <div>
            <button
              class="section-toggle"
              :style="{ color: C.textMute }"
              @click="toggleSection('artifacts')"
            >
              <ChevronDown v-if="expandedSections.artifacts" :size="12" />
              <ChevronRight v-else :size="12" />
              <span class="section-toggle-label">制品</span>
              <span class="section-count" :style="{ color: C.textFaint }">
                {{ FILES.slice(0, 3).length }}
              </span>
            </button>
            <div v-if="expandedSections.artifacts" class="section-content">
              <div
                v-for="file in FILES.slice(0, 3)"
                :key="file.name"
                class="section-item"
              >
                <component :is="resolveFileIcon(file.icon)" :size="12" :style="{ color: C.textMute }" />
                <span class="section-item-text" :style="{ color: C.textMute }">{{ file.name }}</span>
              </div>
            </div>
          </div>

          <!-- References -->
          <div>
            <button
              class="section-toggle"
              :style="{ color: C.textMute }"
              @click="toggleSection('references')"
            >
              <ChevronDown v-if="expandedSections.references" :size="12" />
              <ChevronRight v-else :size="12" />
              <span class="section-toggle-label">引用</span>
              <span class="section-count" :style="{ color: C.textFaint }">
                {{ MEMORIES.slice(0, 2).length }}
              </span>
            </button>
            <div v-if="expandedSections.references" class="section-content">
              <div
                v-for="mem in MEMORIES.slice(0, 2)"
                :key="mem.title"
                class="section-item"
              >
                <Database :size="12" :style="{ color: C.textMute }" />
                <span class="section-item-text" :style="{ color: C.textMute }">{{ mem.title }}</span>
              </div>
            </div>
          </div>

          <!-- Execution logs -->
          <div>
            <button
              class="section-toggle"
              :style="{ color: C.textMute }"
              @click="toggleSection('logs')"
            >
              <ChevronDown v-if="expandedSections.logs" :size="12" />
              <ChevronRight v-else :size="12" />
              <span class="section-toggle-label">执行记录</span>
              <span class="section-count" :style="{ color: C.textFaint }">
                {{ EXECUTION_LOGS.length }}
              </span>
            </button>
            <div v-if="expandedSections.logs" class="section-content-logs">
              <div v-for="log in EXECUTION_LOGS" :key="log.id" class="log-item">
                <div
                  class="log-dot"
                  :style="{
                    background: log.status === 'done' ? C.accentSoft : C.panelAlt,
                    color: log.status === 'done' ? C.accentStrong : C.textMute,
                  }"
                >
                  <Check v-if="log.status === 'done'" :size="6" />
                  <Clock3 v-else :size="6" />
                </div>
                <p
                  class="log-text"
                  :style="{ color: log.status === 'done' ? C.textDim : C.textMute }"
                >
                  {{ log.text }}
                </p>
              </div>
            </div>
          </div>

          <!-- Participants -->
          <div>
            <button
              class="section-toggle"
              :style="{ color: C.textMute }"
              @click="toggleSection('participants')"
            >
              <ChevronDown v-if="expandedSections.participants" :size="12" />
              <ChevronRight v-else :size="12" />
              <span class="section-toggle-label">参与对象</span>
              <span class="section-count" :style="{ color: C.textFaint }">
                {{ PARTICIPANTS.length }}
              </span>
            </button>
            <div v-if="expandedSections.participants" class="section-content">
              <div v-for="p in PARTICIPANTS" :key="p.name" class="participant-item">
                <div class="participant-left">
                  <div
                    class="participant-icon"
                    :style="{
                      background: p.kind === 'assistant' ? C.text : C.panelAlt,
                      color: p.kind === 'assistant' ? '#fff' : C.textDim,
                    }"
                  >
                    <component :is="resolveParticipantIcon(p.kind)" :size="8" />
                  </div>
                  <span class="section-item-text" :style="{ color: C.textMute }">{{ p.name }}</span>
                </div>
                <span class="participant-status" :style="{ color: C.textFaint }">{{ p.status }}</span>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.shell-right-sidebar {
  display: flex;
  flex-direction: column;
  height: 100%;
  transition: all 0.3s ease-in-out;
  border-left-width: 1px;
  border-left-style: solid;
  padding: 12px;
}

.shell-right-sidebar--collapsed {
  width: 0;
  border-left-width: 0;
  padding: 0;
  overflow: hidden;
}

.shell-right-sidebar-inner {
  display: flex;
  flex-direction: column;
  height: 100%;
  width: 256px;
}

.sidebar-header {
  display: flex;
  align-items: center;
  padding: 0 4px;
  margin-bottom: 16px;
}

.sidebar-title {
  font-size: 13px;
  font-weight: 600;
  font-family: 'Noto Sans SC', sans-serif;
}

.scroll-area {
  flex: 1;
  overflow-y: auto;
  scrollbar-width: none;
}
.scroll-area::-webkit-scrollbar {
  display: none;
}

.thread-info {
  padding: 0 4px;
  margin-bottom: 20px;
}

.thread-title {
  font-size: 13px;
  font-weight: 600;
  font-family: 'Noto Sans SC', sans-serif;
  margin-bottom: 4px;
}

.thread-subtitle {
  font-size: 11px;
  font-family: 'Noto Sans SC', sans-serif;
}

.sections-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.section-toggle {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 32px;
  width: 100%;
  border-radius: 6px;
  padding: 0 8px;
  text-align: left;
  transition: all 0.15s;
  cursor: pointer;
  border: none;
  background: none;
}

.section-toggle:hover {
  background: rgba(0, 0, 0, 0.05);
}

.section-toggle-label {
  min-width: 0;
  flex: 1;
  font-size: 13px;
  font-family: 'Noto Sans SC', sans-serif;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.section-count {
  font-size: 11px;
}

.section-content {
  margin-left: 24px;
  margin-top: 2px;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.section-item {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 28px;
  border-radius: 6px;
  padding: 0 8px;
  transition: all 0.15s;
  cursor: default;
}

.section-item:hover {
  background: rgba(0, 0, 0, 0.05);
}

.section-item-text {
  font-size: 12px;
  font-family: 'Noto Sans SC', sans-serif;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.section-content-logs {
  margin-left: 24px;
  margin-top: 2px;
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding-right: 8px;
}

.log-item {
  display: flex;
  items-center: flex-start;
  gap: 8px;
  padding-top: 2px;
  padding-bottom: 2px;
}

.log-dot {
  margin-top: 4px;
  display: flex;
  align-items: center;
  justify-content: center;
  height: 8px;
  width: 8px;
  border-radius: 9999px;
  flex-shrink: 0;
}

.log-text {
  font-size: 12px;
  font-family: 'Noto Sans SC', sans-serif;
  line-height: 1.5;
}

.participant-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 32px;
  border-radius: 6px;
  padding: 0 8px;
  transition: all 0.15s;
}

.participant-item:hover {
  background: rgba(0, 0, 0, 0.05);
}

.participant-left {
  display: flex;
  align-items: center;
  gap: 8px;
}

.participant-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 16px;
  width: 16px;
  border-radius: 6px;
}

.participant-status {
  font-size: 10px;
  font-family: 'Noto Sans SC', sans-serif;
}
</style>
