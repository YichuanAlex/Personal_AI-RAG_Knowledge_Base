<script setup lang="ts">
import { computed, watch, onMounted, onBeforeUnmount, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  Zap,
  SquarePen,
  Search,
  Bot,
  Clock3,
  Sparkles,
  BookOpen,
  FileText,
  Link2,
  Database,
  ChevronDown,
  ChevronRight,
  Settings,
  Trash2,
  CircleUser,
  LogOut,
} from 'lucide-vue-next'
import { ElMessage } from 'element-plus'
import { useShellStore } from '@/stores/shell'
import { useUserStore } from '@/stores/user'
import { useWorkspaceStore } from '@/stores/workspace'
import { useSessionRuntimeStore } from '@/stores/sessionRuntime'
import { useWorkspaceList } from '@/composables/useWorkspaceList'
import { deleteSession as apiDeleteSession } from '@/api/sessionApi'
import { sessionDetailPath, useActiveSessionId } from '@/composables/useActiveSessionId'
import SessionListStatusIcon from '@/components/shell/SessionListStatusIcon.vue'
import SettingsModal from '@/components/settings/SettingsModal.vue'
import LoginModal from '@/components/auth/LoginModal.vue'
import { NAV } from '@/mock/data'
import { C } from '@/theme/colors'

const store = useShellStore()
const userStore = useUserStore()
const workspaceStore = useWorkspaceStore()
const runtimeStore = useSessionRuntimeStore()
const router = useRouter()
const route = useRoute()
const activeSessionId = useActiveSessionId()

const avatarInitial = computed(() => {
  const name = userStore.displayName || userStore.profile?.username || userStore.userCode || '访'
  return name.slice(0, 1)
})

const userDisplayLabel = computed(() => {
  if (userStore.loggedIn) {
    return `${userStore.displayName || userStore.userId} (${userStore.userId})`
  }
  return '访客 · 点击登录'
})

// ===== 登录弹窗 =====
const showLoginModal = ref(false)
const showUserMenu = ref(false)
const userSectionRef = ref<HTMLElement | null>(null)

function onUserRowClick() {
  if (!userStore.loggedIn) {
    showLoginModal.value = true
    return
  }
  showUserMenu.value = !showUserMenu.value
}

function closeUserMenu() {
  showUserMenu.value = false
}

function onDocumentClick(e: MouseEvent) {
  if (!showUserMenu.value) return
  const el = userSectionRef.value
  if (el && !el.contains(e.target as Node)) {
    showUserMenu.value = false
  }
}

async function onLogout() {
  closeUserMenu()
  await userStore.logout()
  ElMessage.success('已退出登录')
  window.location.reload()
}

// ===== 删除确认状态 =====
const showDeleteConfirm = ref(false)
const deleteTarget = ref<{ type: 'session' | 'workspace', id: string, directory: string, name: string } | null>(null)
const deleting = ref(false)

// ===== 系统设置弹窗 =====
const showSettings = ref(false)

// ===== 多空间分组会话列表 =====
const {
  defaultGroup,
  workspaceSectionCollapsed,
  syncGroups,
  loadSessions,
  loadAllSessions,
  removeSessionFromList,
  getSessions,
  getSessionCount,
  toggleCollapsed,
  toggleDefaultCollapsed,
  toggleWorkspaceSectionCollapsed,
  workspaceSubGroups,
  totalWorkspaceSessionCount,
} = useWorkspaceList()

// 初始同步 + 加载所有空间会话
onMounted(async () => {
  syncGroups()
  await loadAllSessions()
  document.addEventListener('click', onDocumentClick)
})

onBeforeUnmount(() => {
  document.removeEventListener('click', onDocumentClick)
})

// workspace store 变化时同步 groups + 加载新空间会话
watch(() => workspaceStore.workspaces, async () => {
  syncGroups()
  for (const ws of workspaceStore.workspaces) {
    await loadSessions(ws.directory)
  }
}, { deep: true })

// activeWorkspace 变化时静默刷新对应空间会话（已有列表时不显示 loading）
watch(() => workspaceStore.activeWorkspace, (newDir, oldDir) => {
  if (newDir && newDir !== oldDir) loadSessions(newDir)
})

// 新建会话后刷新当前空间列表
watch(activeSessionId, (newId, oldId) => {
  if (newId && !oldId) {
    loadSessions(workspaceStore.activeWorkspace || workspaceStore.defaultWorkspace)
  }
})

watch(
  () => route.fullPath,
  () => {
    store.setMoreMenuOpen(false)
  },
)

// Resolve icon component from NAV icon name string
const iconMap: Record<string, ReturnType<typeof Bot>> = {
  Bot,
  Zap,
  Clock3,
  Sparkles,
  BookOpen,
}

function resolveIcon(name: string) {
  return iconMap[name] ?? Bot
}

const MORE_SUB_ROUTES = {
  files: '/more/files',
  connections: '/more/connections',
  dataSources: '/more/data-sources',
  memories: '/more/memories',
} as const

// Active state for nav items
function isNavActive(id: string): boolean {
  if (id === 'more') {
    return route.path.startsWith('/more') || store.isMoreMenuOpen
  }
  return route.path === `/${id}`
}

function isMoreSubActive(sub: keyof typeof MORE_SUB_ROUTES): boolean {
  return route.path === MORE_SUB_ROUTES[sub]
}

// More flyout submenu click handler
function onMoreSubClick(sub: keyof typeof MORE_SUB_ROUTES) {
  void router.push(MORE_SUB_ROUTES[sub])
  store.setMoreMenuOpen(false)
}

// Nav item click handler
function onNavClick(id: string) {
  if (id === 'more') {
    store.setMoreMenuOpen(!store.isMoreMenuOpen)
    return
  }
  store.setMoreMenuOpen(false)
  void router.push(`/${id}`)
}

function goNewTask() {
  // 清掉欢迎页 pre-session 智能体选择，让新建任务回退到默认构建智能体，
  // 避免上次召唤/立即使用写入的智能体残留到新任务
  const directory = workspaceStore.activeWorkspace || workspaceStore.defaultWorkspace || ''
  if (directory) {
    try {
      sessionStorage.removeItem(`chatmsg:session-picker-agent:__pre_session__:${directory}`)
    } catch {
      /* ignore */
    }
  }
  void router.push('/session')
}

// 会话点击 — 统一 SPA 切换；点击时立即锁定执行态，避免树刷新间隙图标消失
function onSessionClick(sessionId: string, directory: string) {
  const icon = runtimeStore.listStatusIcon(directory, sessionId)
  if (icon === 'stopped') {
    runtimeStore.acknowledge(directory, sessionId)
  } else if (icon === 'busy' || runtimeStore.isInExecutionWatch(directory, sessionId)) {
    runtimeStore.pinBusy(directory, sessionId)
  } else {
    runtimeStore.registerOwner(sessionId, directory)
  }

  const path = sessionDetailPath(sessionId, directory)
  if (directory !== workspaceStore.activeWorkspace) {
    workspaceStore.setActiveWorkspace(directory)
  }
  void router.push(path)
  void runtimeStore.refreshSessionStatus(
    directory,
    sessionId,
    directory,
    sessionId,
  )
}

function sessionListIcon(directory: string, sessionId: string) {
  return runtimeStore.listStatusIcon(directory, sessionId)
}

// ===== 删除操作 =====

function requestDeleteSession(sessionId: string, directory: string, sessionTitle: string) {
  deleteTarget.value = { type: 'session', id: sessionId, directory, name: sessionTitle }
  showDeleteConfirm.value = true
}

function requestDeleteWorkspace(workspaceId: string, directory: string, workspaceName: string) {
  deleteTarget.value = { type: 'workspace', id: workspaceId, directory, name: workspaceName }
  showDeleteConfirm.value = true
}

function cancelDelete() {
  showDeleteConfirm.value = false
  deleteTarget.value = null
}

async function confirmDelete() {
  const target = deleteTarget.value
  if (!target || deleting.value) return

  deleting.value = true
  try {
    if (target.type === 'session') {
      const busy = runtimeStore.isBusy(target.directory, target.id)
      await apiDeleteSession(target.id, target.directory, busy)
      removeSessionFromList(target.directory, target.id)
      runtimeStore.removeMounted(target.directory, target.id)
      if (activeSessionId.value === target.id) {
        void router.push('/session')
      }
      await loadSessions(target.directory, { force: true })
    } else if (target.type === 'workspace') {
      await workspaceStore.removeWorkspace(target.id)
      if (workspaceStore.activeWorkspace === target.directory) {
        workspaceStore.setActiveWorkspace(workspaceStore.defaultWorkspace)
      }
      syncGroups()
    }
    showDeleteConfirm.value = false
    deleteTarget.value = null
  } catch (e) {
    const msg = e instanceof Error ? e.message : '删除失败'
    ElMessage.error(msg)
    if (target.type === 'session') {
      await loadSessions(target.directory, { force: true })
    }
  } finally {
    deleting.value = false
  }
}

// 辅助：判断会话是否活跃
function isSessionActive(sessionId: string, directory: string): boolean {
  return activeSessionId.value === sessionId
    && workspaceStore.activeWorkspace === directory
}

// 辅助：获取 workspace id by directory
function getWorkspaceId(directory: string): string {
  const ws = workspaceStore.workspaces.find(w => w.directory === directory)
  return ws?.id ?? ''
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
    <!-- ===== 删除确认对话框 ===== -->
    <Teleport to="body">
      <Transition name="modal">
        <div v-if="showDeleteConfirm" class="delete-overlay" @click.self="cancelDelete">
          <div class="delete-dialog" :style="{ background: C.panel, borderColor: C.border }" @click.stop>
            <p class="delete-dialog-title" :style="{ color: C.text }">
              {{ deleteTarget?.type === 'workspace' ? '删除工作空间' : '删除会话' }}
            </p>
            <p class="delete-dialog-desc" :style="{ color: C.textMute }">
              确定要删除「{{ deleteTarget?.name }}」吗？此操作不可撤销。
            </p>
            <div class="delete-dialog-actions">
              <button class="delete-dialog-btn cancel" :style="{ color: C.textMute }" @click="cancelDelete">取消</button>
              <button
                class="delete-dialog-btn confirm"
                :style="{ background: C.danger, color: C.onDark }"
                :disabled="deleting"
                @click.stop="confirmDelete"
              >
                {{ deleting ? '删除中…' : '删除' }}
              </button>
            </div>
          </div>
        </div>
      </Transition>
    </Teleport>

    <div class="shell-sidebar-inner">
      <!-- App logo -->
      <div class="sidebar-logo">
        <div class="logo-icon" :style="{ background: C.text, color: C.onDark }">
          <Zap :size="14" />
        </div>
        <p class="logo-title" :style="{ color: C.text }">灵犀智能体平台</p>
      </div>

      <!-- New task button -->
      <button
        class="sidebar-btn"
        :style="{ color: C.textMute }"
        @click="goNewTask()"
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
          :class="{ 'nav-item--active': isNavActive(item.id) }"
          :style="{ color: isNavActive(item.id) ? C.text : C.textMute }"
          @click="onNavClick(item.id)"
        >
          <component :is="resolveIcon(item.icon)" :size="14" class="shrink-0" />
          <span class="nav-label">{{ item.label }}</span>
          <span class="nav-hint" :style="{ color: C.textFaint }">{{ item.hint }}</span>
        </button>
      </div>

      <!-- More flyout：独立于 nav-section，避免展开时 flex gap 顶动下方列表 -->
      <div v-show="store.isMoreMenuOpen" class="flyout-host">
        <Transition name="flyout">
          <div v-if="store.isMoreMenuOpen" class="flyout-wrapper">
            <div class="flyout-overlay" @click="store.setMoreMenuOpen(false)" />
            <div
              class="flyout-menu"
              :style="{ background: C.panel, borderColor: C.border }"
            >
              <div class="flyout-group">
                <button
                  class="flyout-item"
                  :style="{ background: isMoreSubActive('files') ? 'rgba(24,33,22,0.08)' : '' }"
                  @click="onMoreSubClick('files')"
                >
                  <FileText :size="15" :style="{ color: C.textDim }" />
                  <span class="flyout-item-label" :style="{ color: C.text }">我的文件</span>
                </button>
              </div>

              <div class="flyout-divider" :style="{ background: C.border }" />

              <div class="flyout-group">
                <button
                  class="flyout-item"
                  :style="{ background: isMoreSubActive('connections') ? 'rgba(24,33,22,0.08)' : '' }"
                  @click="onMoreSubClick('connections')"
                >
                  <Link2 :size="15" :style="{ color: C.textDim }" />
                  <span class="flyout-item-label" :style="{ color: C.text }">连接器</span>
                </button>
                <button
                  class="flyout-item"
                  :style="{ background: isMoreSubActive('dataSources') ? 'rgba(24,33,22,0.08)' : '' }"
                  @click="onMoreSubClick('dataSources')"
                >
                  <Database :size="15" :style="{ color: C.textDim }" />
                  <span class="flyout-item-label" :style="{ color: C.text }">数据源</span>
                </button>
                <button
                  class="flyout-item"
                  :style="{ background: isMoreSubActive('memories') ? 'rgba(24,33,22,0.08)' : '' }"
                  @click="onMoreSubClick('memories')"
                >
                  <Sparkles :size="15" :style="{ color: C.textDim }" />
                  <span class="flyout-item-label" :style="{ color: C.text }">记忆</span>
                </button>
              </div>
            </div>
          </div>
        </Transition>
      </div>

      <!-- Scrollable content: 两级分组会话列表 -->
      <div class="scroll-area">
        <!-- ===== 第一级：任务 ===== -->
        <div class="section-group">
          <button
            class="section-header"
            @click="toggleDefaultCollapsed()"
          >
            <ChevronDown v-if="!defaultGroup.collapsed" :size="12" :style="{ color: C.textFaint }" />
            <ChevronRight v-else :size="12" :style="{ color: C.textFaint }" />
            <span class="section-title" :style="{ color: C.textFaint }">任务</span>
            <span class="section-count" :style="{ color: C.textFaint }">{{ defaultGroup.sessions.length }}</span>
          </button>

          <!-- default 空间的会话 -->
          <div v-if="!defaultGroup.collapsed" class="session-list">
            <div
              v-if="defaultGroup.loading && defaultGroup.sessions.length === 0"
              class="thread-loading"
              :style="{ color: C.textFaint }"
            >
              加载中...
            </div>
            <button
              v-for="session in defaultGroup.sessions"
              :key="session.id"
              class="hover-row"
              :class="{ 'hover-row--active': isSessionActive(session.id, workspaceStore.defaultWorkspace) }"
              @click="onSessionClick(session.id, workspaceStore.defaultWorkspace)"
            >
              <span
                class="hover-row-title"
                :style="{ color: isSessionActive(session.id, workspaceStore.defaultWorkspace) ? C.text : C.textMute }"
              >{{ session.title }}</span>
              <SessionListStatusIcon
                v-if="sessionListIcon(workspaceStore.defaultWorkspace, session.id)"
                :kind="sessionListIcon(workspaceStore.defaultWorkspace, session.id)!"
              />
              <span class="hover-row-action" @click.stop="requestDeleteSession(session.id, workspaceStore.defaultWorkspace, session.title)">
                <Trash2 :size="13" />
              </span>
            </button>
          </div>
        </div>

        <!-- ===== 第一级：工作空间 ===== -->
        <div v-if="workspaceSubGroups().length > 0" class="section-group">
          <button
            class="section-header"
            @click="toggleWorkspaceSectionCollapsed()"
          >
            <ChevronDown v-if="!workspaceSectionCollapsed" :size="12" :style="{ color: C.textFaint }" />
            <ChevronRight v-else :size="12" :style="{ color: C.textFaint }" />
            <span class="section-title" :style="{ color: C.textFaint }">工作空间</span>
            <span class="section-count" :style="{ color: C.textFaint }">{{ totalWorkspaceSessionCount() }}</span>
          </button>

          <!-- 第二级：各具体工作空间 -->
          <div v-if="!workspaceSectionCollapsed" class="workspace-sub-list">
            <div
              v-for="group in workspaceSubGroups()"
              :key="group.directory"
              class="workspace-sub-group"
            >
              <!-- 工作空间名称标题 + 悬浮删除（不随子会话选中而高亮） -->
              <div
                class="hover-row hover-row--ws"
                @click="toggleCollapsed(group.directory)"
              >
                <ChevronDown v-if="!group.collapsed" :size="10" :style="{ color: C.textFaint }" />
                <ChevronRight v-else :size="10" :style="{ color: C.textFaint }" />
                <span
                  class="hover-row-title"
                  :style="{ color: C.textMute }"
                >{{ group.name }}</span>
                <span class="hover-row-count" :style="{ color: C.textFaint }">{{ group.sessions.length }}</span>
                <span class="hover-row-action" @click.stop="requestDeleteWorkspace(getWorkspaceId(group.directory), group.directory, group.name)">
                  <Trash2 :size="13" />
                </span>
              </div>

              <!-- 该空间的会话列表 -->
              <div v-if="!group.collapsed" class="session-list session-list--nested">
                <div
                  v-if="group.loading && group.sessions.length === 0"
                  class="thread-loading"
                  :style="{ color: C.textFaint }"
                >
                  加载中...
                </div>
                <button
                  v-for="session in group.sessions"
                  :key="session.id"
                  class="hover-row"
                  :class="{ 'hover-row--active': isSessionActive(session.id, group.directory) }"
                  @click="onSessionClick(session.id, group.directory)"
                >
                  <span
                    class="hover-row-title"
                    :style="{ color: isSessionActive(session.id, group.directory) ? C.text : C.textMute }"
                  >{{ session.title }}</span>
                  <SessionListStatusIcon
                    v-if="sessionListIcon(group.directory, session.id)"
                    :kind="sessionListIcon(group.directory, session.id)!"
                  />
                  <span class="hover-row-action" @click.stop="requestDeleteSession(session.id, group.directory, session.title)">
                    <Trash2 :size="13" />
                  </span>
                </button>
              </div>
            </div>
          </div>
        </div>
      </div>

      <!-- Bottom user section -->
      <div ref="userSectionRef" class="user-section">
        <Transition name="user-menu">
          <div
            v-if="showUserMenu && userStore.loggedIn"
            class="user-menu-popover"
            :style="{ background: C.panel, borderColor: C.border }"
            @click.stop
          >
            <button
              type="button"
              class="user-menu-item"
              @click="onLogout"
            >
              <LogOut :size="15" :style="{ color: C.textDim }" />
              <span class="user-menu-label" :style="{ color: C.text }">注销</span>
            </button>
          </div>
        </Transition>
        <div class="user-row" @click="onUserRowClick">
          <div
            class="user-avatar"
            :style="userStore.loggedIn
              ? { background: C.accentSoft, color: C.accentStrong }
              : { background: 'rgba(24, 33, 22, 0.06)', color: C.textMute }"
          >
            <CircleUser v-if="!userStore.loggedIn" :size="16" :stroke-width="2" />
            <span v-else>{{ avatarInitial }}</span>
          </div>
          <span class="user-name" :style="{ color: C.text }">{{ userDisplayLabel }}</span>
          <div class="user-actions">
            <button
              class="user-action-btn"
              :style="{ color: C.textMute }"
              title="系统设置"
              @click.stop="showSettings = true"
            >
              <Settings :size="14" />
            </button>
          </div>
        </div>
      </div>
    </div>

    <!-- 系统设置弹窗 -->
    <SettingsModal :show="showSettings" @close="showSettings = false" />
    <LoginModal :show="showLoginModal" @close="showLoginModal = false" />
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
  padding: var(--lx-col-header-pt) 12px 12px 12px;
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
  padding: 0 4px;
  margin-bottom: 16px;
  min-height: var(--lx-col-header-row-h);
  box-sizing: border-box;
}

.logo-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 26px;
  width: 26px;
  flex-shrink: 0;
  border-radius: 8px;
}

.logo-title {
  font-size: var(--lx-col-header-title-size);
  font-weight: var(--lx-col-header-title-weight);
  line-height: var(--lx-col-header-title-lh);
  font-family: var(--lx-font-heading);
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
  background: rgba(24, 33, 22, 0.06);
}

.sidebar-btn-label {
  font-size: 13px;
  font-weight: 500;
  font-family: var(--lx-font-body);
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
  transition: background-color 0.15s, color 0.15s;
  cursor: pointer;
  border: none;
  background: transparent;
  width: 100%;
}

.nav-item:hover {
  background: rgba(24, 33, 22, 0.06);
}

.nav-item--active {
  background: rgba(24, 33, 22, 0.08);
}

.nav-label {
  font-size: 13px;
  font-weight: 500;
  font-family: var(--lx-font-body);
}

.nav-hint {
  margin-left: auto;
  max-width: 72px;
  font-size: 11px;
  font-family: var(--lx-font-body);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* ---- Flyout submenu ---- */
.flyout-host {
  position: relative;
  height: 0;
  flex-shrink: 0;
  overflow: visible;
  z-index: 50;
}

.flyout-wrapper {
  position: absolute;
  left: 0;
  top: 0;
  width: 0;
  height: 0;
  overflow: visible;
}

.flyout-overlay { position: fixed; inset: 0; z-index: 40; }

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

.flyout-group { display: flex; flex-direction: column; padding: 6px 6px 2px; }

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

.flyout-item:hover { background: rgba(24, 33, 22, 0.06); }
.flyout-item-label { font-size: 13px; font-weight: 500; font-family: var(--lx-font-body); }
.flyout-divider { margin: 4px 8px; height: 1px; }

.flyout-enter-active { transition: all 0.15s ease-out; }
.flyout-leave-active { transition: all 0.15s ease-in; }
.flyout-enter-from { opacity: 0; transform: translateX(-10px) scale(0.95); }
.flyout-leave-to { opacity: 0; transform: translateX(-10px) scale(0.95); }

/* ---- Scrollable area ---- */
.scroll-area {
  flex: 1;
  overflow-y: auto;
  padding-bottom: 16px;
  scrollbar-width: none;
}
.scroll-area::-webkit-scrollbar { display: none; }

/* ---- Section group (一级标题: 任务/工作空间) ---- */
.section-group { margin-bottom: 12px; }

.section-header {
  display: flex;
  align-items: center;
  gap: 6px;
  height: 24px;
  padding: 0 4px;
  cursor: pointer;
  border: none;
  background: none;
  width: 100%;
  margin-bottom: 4px;
  justify-content: flex-start;
}

.section-title {
  font-size: 11px;
  font-weight: 600;
  font-family: var(--lx-font-body);
  letter-spacing: 0.5px;
}

.section-count {
  font-size: 11px;
  font-family: var(--lx-font-body);
}

/* ---- Hover row: 通用行组件（会话 + 工作空间子标题） ---- */
.hover-row {
  display: flex;
  align-items: center;
  gap: 6px;
  width: 100%;
  height: 30px;
  border-radius: 6px;
  padding: 0 8px;
  text-align: left;
  transition: all 0.15s;
  cursor: pointer;
  border: none;
  background: none;
  margin-bottom: 2px;
}

.hover-row:hover {
  background: rgba(24, 33, 22, 0.06);
}

.hover-row--active {
  background: rgba(24, 33, 22, 0.08);
}

.hover-row:hover.hover-row--active {
  background: rgba(24, 33, 22, 0.1);
}

.hover-row-title {
  font-size: 13px;
  font-weight: 400;
  font-family: var(--lx-font-body);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  flex: 1;
  min-width: 0;
}

.hover-row--active .hover-row-title {
  font-weight: 500;
}

.hover-row--ws .hover-row-title {
  font-size: 13px;
  font-weight: 500;
}

.hover-row-count {
  font-size: 11px;
  font-family: var(--lx-font-body);
}

.hover-row-action {
  display: none;
  align-items: center;
  justify-content: center;
  width: 20px;
  height: 20px;
  border-radius: 4px;
  flex-shrink: 0;
  cursor: pointer;
  color: var(--lx-text-faint);
  transition: all 0.15s;
}

.hover-row:hover .hover-row-action {
  display: flex;
}

.hover-row-action:hover {
  background: var(--lx-hover-strong);
  color: var(--lx-danger);
}

/* ---- Session list ---- */
.session-list { margin-bottom: 4px; }
.session-list--nested { padding-left: 10px; }

.thread-loading {
  padding: 8px 12px;
  font-size: 13px;
  font-family: var(--lx-font-body);
}

/* ---- Workspace sub-group (二级) ---- */
.workspace-sub-list { margin-bottom: 4px; }
.workspace-sub-group { margin-bottom: 2px; }

/* ---- Delete dialog ---- */
.delete-overlay {
  position: fixed;
  inset: 0;
  z-index: 100;
  display: flex;
  align-items: center;
  justify-content: center;
  background: rgba(0, 0, 0, 0.3);
}

.delete-dialog {
  width: 320px;
  border-radius: 12px;
  border: 1px solid;
  padding: 20px;
  box-shadow: 0 8px 24px rgba(43, 54, 40, 0.15);
}

.delete-dialog-title {
  font-size: 15px;
  font-weight: 600;
  font-family: var(--lx-font-heading);
  margin-bottom: 8px;
}

.delete-dialog-desc {
  font-size: 13px;
  font-family: var(--lx-font-body);
  margin-bottom: 16px;
}

.delete-dialog-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

.delete-dialog-btn {
  height: 32px;
  border-radius: 6px;
  padding: 0 16px;
  font-size: 13px;
  font-weight: 500;
  font-family: var(--lx-font-body);
  border: none;
  cursor: pointer;
  transition: all 0.15s;
}

.delete-dialog-btn.cancel {
  background: rgba(24, 33, 22, 0.06);
}

.delete-dialog-btn.cancel:hover {
  background: rgba(24, 33, 22, 0.10);
}

.delete-dialog-btn.confirm:hover {
  opacity: 0.9;
}

.modal-enter-active { transition: all 0.2s ease-out; }
.modal-leave-active { transition: all 0.15s ease-in; }
.modal-enter-from { opacity: 0; }
.modal-leave-to { opacity: 0; }
.modal-enter-from .delete-dialog { transform: scale(0.95); }
.modal-leave-to .delete-dialog { transform: scale(0.95); }

/* ---- User section ---- */
.user-section {
  position: relative;
  margin-top: auto;
  padding-top: 4px;
  padding-bottom: 4px;
}

.user-menu-popover {
  position: absolute;
  left: 4px;
  bottom: calc(100% + 8px);
  z-index: 20;
  min-width: 128px;
  border: 1px solid;
  border-radius: 12px;
  padding: 6px;
  box-shadow: 0 8px 24px rgba(43, 54, 40, 0.12);
  overflow: hidden;
}

.user-menu-item {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  border: none;
  background: transparent;
  border-radius: 8px;
  padding: 8px 10px;
  font-size: 13px;
  font-weight: 500;
  font-family: var(--lx-font-body);
  text-align: left;
  cursor: pointer;
  transition: background 0.15s, color 0.15s;
}

.user-menu-label {
  line-height: 1;
}

.user-menu-item:hover {
  background: rgba(24, 33, 22, 0.06);
}

.user-menu-enter-active,
.user-menu-leave-active {
  transition: opacity 0.15s ease, transform 0.15s ease;
}

.user-menu-enter-from,
.user-menu-leave-to {
  opacity: 0;
  transform: translateY(4px);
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

.user-row:hover { background: rgba(24, 33, 22, 0.06); }

.user-avatar {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 28px;
  width: 28px;
  border-radius: 9999px;
  font-size: 12px;
  font-weight: 600;
  flex-shrink: 0;
}

.user-name {
  font-size: 13px;
  font-weight: 500;
  font-family: var(--lx-font-body);
  flex: 1;
  margin-left: 6px;
}

.user-actions { display: flex; align-items: center; gap: 4px; }

.user-action-btn {
  border-radius: 6px;
  padding: 6px;
  transition: all 0.15s;
  cursor: pointer;
  border: none;
  background: none;
}

.user-action-btn:hover { background: rgba(24, 33, 22, 0.10); }
</style>
