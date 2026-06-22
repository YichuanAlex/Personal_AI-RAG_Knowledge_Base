<script setup lang="ts">
import { computed } from 'vue'
import {
  Zap,
  SquarePen,
  Search,
  Bot,
  Clock3,
  Sparkles,
  FileText,
  Link2,
  Database,
  ChevronDown,
  FolderOpen,
  Plus,
  Settings,
} from 'lucide-vue-next'
import { useShellStore } from '@/stores/shell'
import { THREADS, PROJECT_GROUPS, NAV } from '@/mock/data'
import { C } from '@/theme/colors'

const store = useShellStore()

// Resolve icon component from NAV icon name string
const iconMap: Record<string, ReturnType<typeof Bot>> = {
  Bot,
  Zap,
  Clock3,
  Sparkles,
}

function resolveIcon(name: string) {
  return iconMap[name] ?? Bot
}

// Active state for nav items
function isNavActive(id: string): boolean {
  return store.section === id || (id === 'more' && store.isMoreMenuOpen)
}

// More flyout submenu click handler
function onMoreSubClick(subPage: 'files' | 'connections' | 'dataSources' | 'memories') {
  store.setSection('more')
  store.setMoreSubPage(subPage)
  store.setMoreMenuOpen(false)
}

// Nav item click handler
function onNavClick(id: string) {
  if (id === 'more') {
    store.setMoreMenuOpen(!store.isMoreMenuOpen)
  } else {
    store.setSection(id as 'agents' | 'skills' | 'automation' | 'more')
    store.setMoreMenuOpen(false)
  }
}

// Thread click handler
function onThreadClick(threadId: number) {
  store.setSection('tasks')
  store.setActiveThread(threadId)
}

const sidebarStyle = computed(() => ({
  borderColor: store.isLeftSidebarOpen ? C.border : 'transparent',
  background: C.sidebar,
  width: store.isLeftSidebarOpen ? 248 : 0,
  opacity: store.isLeftSidebarOpen ? 1 : 0,
}))
</script>

<template>
  <div
    class="shell-sidebar"
    :class="{ 'shell-sidebar--collapsed': !store.isLeftSidebarOpen }"
    :style="sidebarStyle"
  >
    <div class="shell-sidebar-inner">
      <!-- App logo -->
      <div class="sidebar-logo">
        <div class="logo-icon" :style="{ background: C.text, color: '#fff' }">
          <Zap :size="14" />
        </div>
        <p class="logo-title" :style="{ color: C.text }">灵犀智能体平台</p>
      </div>

      <!-- New task button -->
      <button
        class="sidebar-btn"
        :style="{ color: C.textMute }"
        @click="store.setSection('tasks')"
      >
        <SquarePen :size="14" class="shrink-0" />
        <span class="sidebar-btn-label">新建任务</span>
      </button>

      <!-- Search button -->
      <button
        class="sidebar-btn"
        :style="{ color: C.textMute }"
      >
        <Search :size="14" class="shrink-0" />
        <span class="sidebar-btn-label">搜索</span>
      </button>

      <!-- NAV section -->
      <div class="nav-section">
        <button
          v-for="item in NAV"
          :key="item.id"
          class="nav-item"
          :style="{
            background: isNavActive(item.id) ? 'rgba(24,33,22,0.08)' : '',
            color: isNavActive(item.id) ? C.text : C.textMute,
          }"
          @click="onNavClick(item.id)"
        >
          <component :is="resolveIcon(item.icon)" :size="14" class="shrink-0" />
          <span class="nav-label">{{ item.label }}</span>
          <span class="nav-hint" :style="{ color: C.textFaint }">{{ item.hint }}</span>
        </button>

        <!-- More flyout submenu -->
        <Transition name="flyout">
          <div v-if="store.isMoreMenuOpen" class="flyout-wrapper">
            <div class="flyout-overlay" @click="store.setMoreMenuOpen(false)" />
            <div
              class="flyout-menu"
              :style="{ background: C.panel, borderColor: C.border }"
            >
              <div class="flyout-group">
                <button class="flyout-item" @click="onMoreSubClick('files')">
                  <FileText :size="15" :style="{ color: C.textDim }" />
                  <span class="flyout-item-label" :style="{ color: C.text }">我的文件</span>
                </button>
              </div>

              <div class="flyout-divider" :style="{ background: C.border }" />

              <div class="flyout-group">
                <button class="flyout-item" @click="onMoreSubClick('connections')">
                  <Link2 :size="15" :style="{ color: C.textDim }" />
                  <span class="flyout-item-label" :style="{ color: C.text }">连接</span>
                </button>
                <button class="flyout-item" @click="onMoreSubClick('dataSources')">
                  <Database :size="15" :style="{ color: C.textDim }" />
                  <span class="flyout-item-label" :style="{ color: C.text }">数据源</span>
                </button>
                <button class="flyout-item" @click="onMoreSubClick('memories')">
                  <Sparkles :size="15" :style="{ color: C.textDim }" />
                  <span class="flyout-item-label" :style="{ color: C.text }">记忆管理</span>
                </button>
              </div>
            </div>
          </div>
        </Transition>
      </div>

      <!-- Scrollable content: threads + project groups -->
      <div class="scroll-area">
        <!-- Thread list header -->
        <div class="section-header">
          <span class="section-title" :style="{ color: C.textFaint }">
            任务（{{ THREADS.length }}）
          </span>
          <button class="section-header-btn" :style="{ color: C.textFaint }">
            <ChevronDown :size="12" />
          </button>
        </div>

        <!-- Thread items -->
        <div class="thread-list">
          <button
            v-for="thread in THREADS"
            :key="thread.id"
            class="thread-item"
            :style="{
              background: store.section === 'tasks' && store.activeThread === thread.id
                ? 'rgba(24,33,22,0.08)' : '',
            }"
            @click="onThreadClick(thread.id)"
          >
            <div class="thread-row">
              <p
                class="thread-title"
                :style="{
                  color: store.section === 'tasks' && store.activeThread === thread.id
                    ? C.text : C.textMute,
                }"
              >
                {{ thread.title }}
              </p>
              <span class="thread-time" :style="{ color: C.textFaint }">{{ thread.updated }}</span>
            </div>
          </button>
        </div>

        <!-- Project groups header -->
        <div class="section-header">
          <span class="section-title" :style="{ color: C.textFaint }">
            工作空间（{{ PROJECT_GROUPS.length }}）
          </span>
          <button class="section-header-btn" :style="{ color: C.textFaint }">
            <Plus :size="12" />
          </button>
        </div>

        <!-- Project group items -->
        <div class="project-list">
          <div v-for="project in PROJECT_GROUPS" :key="project.name" class="project-group">
            <button class="project-header" :style="{ color: C.textMute }">
              <ChevronDown :size="12" />
              <FolderOpen :size="14" />
              <span class="project-name">{{ project.name }}</span>
              <span class="project-count" :style="{ color: C.textFaint }">
                {{ project.sessions.length }}
              </span>
            </button>
            <div class="project-sessions">
              <button
                v-for="session in project.sessions"
                :key="`${project.name}-${session.id}`"
                class="session-item"
                @click="store.setSection('tasks')"
              >
                <span class="session-title" :style="{ color: C.textMute }">
                  {{ session.title }}
                </span>
              </button>
            </div>
          </div>
        </div>
      </div>

      <!-- Bottom user section -->
      <div class="user-section">
        <div class="user-row">
          <div class="user-avatar" :style="{ background: C.accentSoft, color: C.accentStrong }">
            陈
          </div>
          <span class="user-name" :style="{ color: C.text }">15035162217</span>
          <div class="user-actions">
            <button class="user-action-btn" :style="{ color: C.textMute }">
              <Settings :size="14" />
            </button>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.shell-sidebar {
  display: flex;
  flex-direction: column;
  height: 100%;
  transition: all 0.3s ease-in-out;
  border-right-width: 1px;
  border-right-style: solid;
  padding: 12px 12px 12px 12px;
}

.shell-sidebar--collapsed {
  width: 0;
  border-right-width: 0;
  padding: 0;
  overflow: hidden;
}

.shell-sidebar-inner {
  display: flex;
  flex-direction: column;
  height: 100%;
  width: 224px;
}

/* ---- Logo ---- */
.sidebar-logo {
  display: flex;
  align-items: center;
  gap: 8px;
  padding-left: 4px;
  padding-right: 4px;
  margin-bottom: 16px;
}

.logo-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 28px;
  width: 28px;
  flex-shrink: 0;
  border-radius: 8px;
}

.logo-title {
  font-size: 13px;
  font-weight: 600;
  font-family: 'Plus Jakarta Sans', 'Noto Sans SC', sans-serif;
}

/* ---- Sidebar buttons ---- */
.sidebar-btn {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 32px;
  border-radius: 6px;
  padding: 0 8px;
  text-align: left;
  transition: all 0.15s;
  cursor: pointer;
  border: none;
  background: none;
  width: 100%;
  margin-bottom: 2px;
}

.sidebar-btn:hover {
  background: rgba(0, 0, 0, 0.05);
}

.sidebar-btn-label {
  font-size: 13px;
  font-weight: 500;
  font-family: 'Noto Sans SC', sans-serif;
}

/* ---- NAV section ---- */
.nav-section {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 2px;
  margin-bottom: 20px;
}

.nav-item {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 32px;
  border-radius: 6px;
  padding: 0 8px;
  text-align: left;
  transition: all 0.15s;
  cursor: pointer;
  border: none;
  background: none;
  width: 100%;
}

.nav-item:hover {
  background: rgba(0, 0, 0, 0.05);
}

.nav-label {
  font-size: 13px;
  font-weight: 500;
  font-family: 'Noto Sans SC', sans-serif;
}

.nav-hint {
  margin-left: auto;
  max-width: 72px;
  font-size: 11px;
  font-family: 'Noto Sans SC', sans-serif;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* ---- Flyout submenu ---- */
.flyout-wrapper {
  position: relative;
}

.flyout-overlay {
  position: fixed;
  inset: 0;
  z-index: 40;
}

.flyout-menu {
  position: absolute;
  left: 230px;
  bottom: 0;
  z-index: 50;
  width: 160px;
  overflow: hidden;
  border-radius: 12px;
  border-width: 1px;
  border-style: solid;
  box-shadow: 0 8px 24px rgba(43, 54, 40, 0.12);
}

.flyout-group {
  display: flex;
  flex-direction: column;
  padding: 6px 6px 2px;
}

.flyout-item {
  display: flex;
  align-items: center;
  gap: 10px;
  border-radius: 8px;
  padding: 8px 10px;
  transition: all 0.15s;
  cursor: pointer;
  border: none;
  background: none;
  width: 100%;
}

.flyout-item:hover {
  background: rgba(0, 0, 0, 0.05);
}

.flyout-item-label {
  font-size: 13px;
  font-weight: 500;
  font-family: 'Noto Sans SC', sans-serif;
}

.flyout-divider {
  margin: 4px 8px;
  height: 1px;
}

/* Flyout transition */
.flyout-enter-active {
  transition: all 0.15s ease-out;
}
.flyout-leave-active {
  transition: all 0.15s ease-in;
}
.flyout-enter-from {
  opacity: 0;
  transform: translateX(-10px) scale(0.95);
}
.flyout-leave-to {
  opacity: 0;
  transform: translateX(-10px) scale(0.95);
}

/* ---- Scrollable area ---- */
.scroll-area {
  flex: 1;
  overflow-y: auto;
  padding-bottom: 16px;
  scrollbar-width: none;
}

.scroll-area::-webkit-scrollbar {
  display: none;
}

/* ---- Section headers ---- */
.section-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 8px;
  margin-bottom: 6px;
  margin-top: 2px;
}

.section-title {
  font-size: 11px;
  font-weight: 500;
  font-family: 'Noto Sans SC', sans-serif;
}

.section-header-btn {
  border-radius: 6px;
  padding: 4px;
  cursor: pointer;
  border: none;
  background: none;
}

/* ---- Thread list ---- */
.thread-list {
  margin-bottom: 8px;
}

.thread-item {
  width: 100%;
  border-radius: 6px;
  padding: 6px 8px;
  text-align: left;
  transition: all 0.15s;
  cursor: pointer;
  border: none;
  background: none;
  margin-bottom: 2px;
}

.thread-item:hover {
  background: rgba(0, 0, 0, 0.05);
}

.thread-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.thread-title {
  font-size: 13px;
  font-family: 'Noto Sans SC', sans-serif;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  flex: 1;
  min-width: 0;
}

.thread-time {
  font-size: 11px;
  font-family: 'Noto Sans SC', sans-serif;
  flex-shrink: 0;
}

/* ---- Project groups ---- */
.project-list {
  margin-bottom: 8px;
}

.project-group {
  margin-bottom: 6px;
}

.project-header {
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

.project-name {
  font-size: 13px;
  font-family: 'Noto Sans SC', sans-serif;
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.project-count {
  font-size: 11px;
}

.project-sessions {
  margin-left: 24px;
  margin-top: 2px;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.session-item {
  height: 28px;
  border-radius: 6px;
  padding: 0 8px;
  text-align: left;
  transition: all 0.15s;
  cursor: pointer;
  border: none;
  background: none;
  width: 100%;
}

.session-item:hover {
  background: rgba(0, 0, 0, 0.05);
}

.session-title {
  display: block;
  font-size: 12px;
  font-family: 'Noto Sans SC', sans-serif;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* ---- User section ---- */
.user-section {
  margin-top: auto;
  padding-top: 4px;
  padding-bottom: 4px;
}

.user-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  border-radius: 8px;
  padding: 8px;
  transition: all 0.15s;
  cursor: pointer;
}

.user-row:hover {
  background: rgba(0, 0, 0, 0.05);
}

.user-avatar {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 28px;
  width: 28px;
  border-radius: 9999px;
  font-size: 12px;
  font-weight: 600;
}

.user-name {
  font-size: 13px;
  font-weight: 500;
  font-family: 'Noto Sans SC', sans-serif;
  flex: 1;
}

.user-actions {
  display: flex;
  align-items: center;
  gap: 4px;
}

.user-action-btn {
  border-radius: 6px;
  padding: 6px;
  transition: all 0.15s;
  cursor: pointer;
  border: none;
  background: none;
}

.user-action-btn:hover {
  background: rgba(0, 0, 0, 0.1);
}
</style>
