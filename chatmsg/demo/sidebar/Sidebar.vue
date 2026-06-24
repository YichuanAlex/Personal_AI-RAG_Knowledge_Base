<template>
  <aside class="session-sidebar" :class="{ collapsed }">
    <!-- 头部 -->
    <div class="sidebar-header">
      <span class="sidebar-header__title">会话</span>
      <button
        type="button"
        class="sidebar-header__toggle"
        :aria-label="collapsed ? '展开侧边栏' : '折叠侧边栏'"
        @click="$emit('toggleCollapsed')"
      >
        <svg width="16" height="16" viewBox="0 0 16 16" fill="currentColor" xmlns="http://www.w3.org/2000/svg">
          <path v-if="!collapsed" d="M3 2.5a.5.5 0 0 1 .854-.354l5 5a.5.5 0 0 1 0 .708l-5 5A.5.5 0 0 1 3 12.293V2.5zM9 2.5a.5.5 0 0 1 .854-.354l5 5a.5.5 0 0 1 0 .708l-5 5A.5.5 0 0 1 9 12.293V2.5z" />
          <path v-else d="M13 2.5a.5.5 0 0 0-.854-.354l-5 5a.5.5 0 0 0 0 .708l5 5a.5.5 0 0 0 .854-.354V2.5zM7 2.5a.5.5 0 0 0-.854-.354l-5 5a.5.5 0 0 0 0 .708l5 5a.5.5 0 0 0 .854-.354V2.5z" />
        </svg>
      </button>
    </div>

    <!-- 操作区：新会话 + 搜索 -->
    <div class="sidebar-actions">
      <button type="button" class="sidebar-btn--new" @click="$emit('createSession')">
        <svg width="14" height="14" viewBox="0 0 14 14" fill="currentColor" xmlns="http://www.w3.org/2000/svg">
          <path d="M7,0 C10.866,0 14,3.134 14,7 C14,10.866 10.866,14 7,14 C3.134,14 0,10.866 0,7 C0,3.134 3.134,0 7,0 Z M7.5,3.5 C7.224,3.5 7,3.724 7,4 L7,6.5 L4.5,6.5 C4.224,6.5 4,6.724 4,7 C4,7.276 4.224,7.5 4.5,7.5 L7,7.5 L7,10 C7,10.276 7.224,10.5 7.5,10.5 C7.776,10.5 8,10.276 8,10 L8,7.5 L10.5,7.5 C10.776,7.5 11,7.276 11,7 C11,6.724 10.776,6.5 10.5,6.5 L8,6.5 L8,4 C8,3.724 7.776,3.5 7.5,3.5 Z" />
        </svg>
        新的会话
      </button>
      <input
        :value="searchQuery"
        type="text"
        class="sidebar-search"
        placeholder="搜索会话标题..."
        aria-label="搜索会话标题"
        @input="$emit('update:searchQuery', ($event.target as HTMLInputElement).value)"
      />
    </div>

    <!-- 会话列表（整页跳转前保存 scrollTop，返回后恢复，避免列表滚回顶部） -->
    <div ref="listRef" class="sidebar-list">
      <div v-if="loading" class="sidebar-list__loading">加载中…</div>
      <div v-else-if="sessions.length === 0" class="sidebar-list__empty">
        {{ searchQuery ? '无匹配会话' : '暂无会话' }}
      </div>
      <div
        v-for="session in sessions"
        :key="session.id"
        class="sidebar-item"
        :class="{
          active: session.id === currentSessionId,
          editing: isEditing(session.id),
        }"
        role="button"
        :tabindex="isEditing(session.id) ? -1 : 0"
        @click="onItemClick(session)"
        @keydown="onSidebarItemKeydown(session, $event)"
      >
        <input
          v-if="isEditing(session.id)"
          ref="titleInputRef"
          v-model="editingDraft"
          type="text"
          class="sidebar-item__title-input"
          :disabled="editingSaving"
          aria-label="编辑会话标题"
          @click.stop
          @dblclick.stop
          @keydown.enter.stop.prevent="onTitleKeydown($event, session)"
          @keydown.esc.stop.prevent="onTitleKeydown($event, session)"
          @blur="onTitleBlur(session)"
        />
        <span
          v-else
          class="sidebar-item__title"
          :title="session.title"
          @dblclick.stop="startEdit(session)"
        >{{ session.title }}</span>
        <button
          type="button"
          class="sidebar-item__delete"
          title="删除会话"
          @click.stop="$emit('deleteSession', session)"
        >
          <svg width="14" height="14" viewBox="0 0 14 14" fill="currentColor" xmlns="http://www.w3.org/2000/svg">
            <path d="M4.5 2a.5.5 0 0 0-.5.5v1h-1a.5.5 0 0 0 0 1h1v6.5a1.5 1.5 0 0 0 1.5 1.5h3a1.5 1.5 0 0 0 1.5-1.5v-6.5h1a.5.5 0 0 0 0-1h-1v-1a.5.5 0 0 0-.5-.5h-5zM5 3.5h4v1H5v-1zm0 2h.5v5H5v-5zm1.5 0h.5v5h-.5v-5zm1.5 0H8.5v5H8v-5z" />
          </svg>
        </button>
      </div>
    </div>

    <!-- 开始登录（占位） / 状态（cookie） -->
    <div class="sidebar-login-trigger">
      <button
        v-if="!cookieRestAuthMode"
        type="button"
        class="sidebar-btn--login"
        :class="{ 'logged-in': loggedInUserCode !== '' }"
        title="REST 环境请使用底部「连接器」"
      >
        <svg width="14" height="14" viewBox="0 0 14 14" fill="currentColor" xmlns="http://www.w3.org/2000/svg">
          <path v-if="loggedInUserCode" d="M7 0a7 7 0 1 0 0 14A7 7 0 0 0 7 0zm0 1.5a5.5 5.5 0 1 1 0 11 5.5 5.5 0 0 1 0-11zM5.5 7a1 1 0 1 0 2 0 1 1 0 0 0-2 0zm3 0a1 1 0 1 0 2 0 1 1 0 0 0-2 0zm-4.35 3.15a3.5 3.5 0 0 1 5.7 0 .5.5 0 1 1-.85.7 2.5 2.5 0 0 0-4 0 .5.5 0 0 1-.85-.7z" />
          <path v-else d="M7 0a7 7 0 1 0 0 14A7 7 0 0 0 7 0zm0 1.5a5.5 5.5 0 1 1 0 11 5.5 5.5 0 0 1 0-11zM7 3a1 1 0 0 1 1 1v2h2a1 1 0 1 1 0 2H8v2a1 1 0 1 1-2 0V8H5a1 1 0 1 1 0-2h2V6a1 1 0 0 1 1-1z" />
        </svg>
        {{ loggedInUserCode ? `已登录: ${loggedInUserCode}` : '开始登录' }}
      </button>
      <span v-else class="sidebar-btn--login logged-in sidebar-btn--login-readonly">
        {{ loggedInUserCode ? `已登录: ${loggedInUserCode}` : 'REST 未登录' }}
      </span>
    </div>

    <!-- 折叠态快捷按钮 -->
    <div class="sidebar-collapsed-actions">
      <button
        type="button"
        class="sidebar-icon-btn"
        aria-label="新的会话"
        title="新的会话"
        @click="$emit('createSession')"
      >
        <svg width="18" height="18" viewBox="0 0 18 18" fill="currentColor" xmlns="http://www.w3.org/2000/svg">
          <path d="M9,0 C13.97,0 18,4.03 18,9 C18,13.97 13.97,18 9,18 C4.03,18 0,13.97 0,9 C0,4.03 4.03,0 9,0 Z M9.5,4.5 C9.224,4.5 9,4.724 9,5 L9,8.5 L5.5,8.5 C5.224,8.5 5,8.724 5,9 C5,9.276 5.224,9.5 5.5,9.5 L9,9.5 L9,13 C9,13.276 9.224,13.5 9.5,13.5 C9.776,13.5 10,13.276 10,13 L10,9.5 L13.5,9.5 C13.776,9.5 14,9.276 14,9 C14,8.724 13.776,8.5 13.5,8.5 L10,8.5 L10,5 C10,4.724 9.776,4.5 9.5,4.5 Z" />
        </svg>
      </button>
    </div>

    <!-- 删除确认弹窗 -->
    <Teleport to="body">
      <div v-if="showDeleteConfirm" class="sidebar-delete-overlay" @click.self="$emit('cancelDelete')">
        <div class="sidebar-delete-dialog">
          <p class="sidebar-delete-dialog__title">确认删除</p>
          <p class="sidebar-delete-dialog__desc">
            确定要删除会话 <strong>{{ deleteTarget?.title }}</strong> 吗？此操作不可撤销。
          </p>
          <div class="sidebar-delete-dialog__actions">
            <button type="button" class="sidebar-dialog-btn sidebar-dialog-btn--cancel" @click="$emit('cancelDelete')">
              取消
            </button>
            <button
              type="button"
              class="sidebar-dialog-btn sidebar-dialog-btn--danger"
              :disabled="deleting"
              @click="$emit('confirmDelete')"
            >
              {{ deleting ? '删除中…' : '删除' }}
            </button>
          </div>
        </div>
      </div>
    </Teleport>
  </aside>
</template>

<script setup lang="ts">
import { nextTick, ref, watch } from "vue"
import type { SessionItem } from "./useSidebar"
import { useSidebarItemTitleEdit } from "../../src/sidebar/useSidebarItemTitleEdit"
import { isCookieRestAuthMode } from "../../src/session/AgentrtHttp"
import { fetchSessionRestAuth, fetchWorkspaceRestAuth } from "../../src/session/SessionApi"
import { getAgentrtSessionDirectory } from "../../src/session/AgentrtSessionDirectory"

/** 与 demo 侧栏全文跳转（window.location）配套，避免刷新后列表 scroll 归零 */
const SIDEBAR_LIST_SCROLL_KEY = "chatmsg-demo-sidebar-list-scrollTop"

const props = defineProps<{
  sessions: SessionItem[]
  currentSessionId?: string
  searchQuery: string
  loading: boolean
  collapsed: boolean
  showDeleteConfirm: boolean
  deleteTarget: SessionItem | null
  deleting: boolean
  onRenameSession: (session: SessionItem, title: string) => Promise<boolean>
}>()

const emit = defineEmits<{
  toggleCollapsed: []
  createSession: []
  'update:searchQuery': [value: string]
  navigate: [session: SessionItem]
  deleteSession: [session: SessionItem]
  cancelDelete: []
  confirmDelete: []
}>()

const titleEdit = useSidebarItemTitleEdit({
  onRename: (session, title) => props.onRenameSession(session, title),
})
const { editingDraft, editingSaving, titleInputRef, isEditing, startEdit, onTitleKeydown, onTitleBlur } = titleEdit

const listRef = ref<HTMLElement | null>(null)
const scrollRestoreDone = ref(false)
const loggedInUserCode = ref("")
const cookieRestAuthMode = isCookieRestAuthMode()

async function refreshLoginStatus() {
  const dir = getAgentrtSessionDirectory()
  if (!dir) {
    loggedInUserCode.value = ""
    return
  }
  if (cookieRestAuthMode && props.currentSessionId) {
    const result = await fetchSessionRestAuth(props.currentSessionId, dir)
    loggedInUserCode.value = result.ok && result.userCode ? result.userCode : ""
    return
  }
  const result = await fetchWorkspaceRestAuth(dir)
  loggedInUserCode.value = result.ok && result.userCode ? result.userCode : ""
}

function persistListScrollTop() {
  const el = listRef.value
  if (el) sessionStorage.setItem(SIDEBAR_LIST_SCROLL_KEY, String(el.scrollTop))
}

function tryRestoreListScroll() {
  if (scrollRestoreDone.value) return
  const raw = sessionStorage.getItem(SIDEBAR_LIST_SCROLL_KEY)
  if (raw === null) return
  const el = listRef.value
  if (!el) return
  scrollRestoreDone.value = true
  nextTick(() => {
    el.scrollTop = Number.parseFloat(raw)
    sessionStorage.removeItem(SIDEBAR_LIST_SCROLL_KEY)
  })
}

function onItemClick(session: SessionItem) {
  if (isEditing(session.id)) return
  onSessionNavigate(session)
}

function onSidebarItemKeydown(session: SessionItem, event: KeyboardEvent) {
  if (isEditing(session.id)) return
  if (event.key !== "Enter") return
  event.preventDefault()
  onItemClick(session)
}

async function onSessionNavigate(session: SessionItem) {
  persistListScrollTop()
  emit("navigate", session)
}

watch(
  () => [props.currentSessionId, getAgentrtSessionDirectory()] as const,
  () => {
    void refreshLoginStatus()
  },
  { immediate: true },
)

watch(
  () => [props.loading, props.sessions.length, props.collapsed] as const,
  () => {
    if (props.loading || props.collapsed) return
    tryRestoreListScroll()
  },
  { flush: "post" },
)
</script>
