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
        <svg width="16" height="16" viewBox="0 0 16 16" fill="currentColor">
          <path v-if="!collapsed" d="M3 2.5a.5.5 0 0 1 .854-.354l5 5a.5.5 0 0 1 0 .708l-5 5A.5.5 0 0 1 3 12.293V2.5zM9 2.5a.5.5 0 0 1 .854-.354l5 5a.5.5 0 0 1 0 .708l-5 5A.5.5 0 0 1 9 12.293V2.5z" />
          <path v-else d="M13 2.5a.5.5 0 0 0-.854-.354l-5 5a.5.5 0 0 0 0 .708l5 5a.5.5 0 0 0 .854-.354V2.5zM7 2.5a.5.5 0 0 0-.854-.354l-5 5a.5.5 0 0 0 0 .708l5 5a.5.5 0 0 0 .854-.354V2.5z" />
        </svg>
      </button>
    </div>

    <!-- 操作区：新会话 + 搜索 -->
    <div class="sidebar-actions">
      <button type="button" class="sidebar-btn--new" @click="$emit('createSession')">
        <svg width="14" height="14" viewBox="0 0 14 14" fill="currentColor">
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

    <!-- 圆桌群组入口 -->
    <div v-if="groups && groups.length" class="sidebar-groups">
      <div class="sidebar-groups__title">圆桌群组</div>
      <button
        v-for="g in groups"
        :key="g.id"
        type="button"
        class="sidebar-group-item"
        :title="g.description || g.displayName"
        @click="$emit('startGroup', g.id)"
      >
        <span class="sidebar-group-item__name">{{ g.displayName }}</span>
        <span v-if="g.memberCount" class="sidebar-group-item__badge">{{ g.memberCount }}人</span>
      </button>
    </div>

    <!-- 会话列表 -->
    <div class="sidebar-list">
      <div v-if="loading" class="sidebar-list__loading">加载中…</div>
      <div v-else-if="sessions.length === 0" class="sidebar-list__empty">
        {{ searchQuery ? '无匹配会话' : '暂无会话' }}
      </div>
      <button
        v-for="session in sessions"
        :key="session.id"
        type="button"
        class="sidebar-item"
        :class="{ active: session.id === currentSessionId }"
        @click="$emit('navigate', session.id)"
      >
        <span class="sidebar-item__title">{{ session.title }}</span>
        <span
          class="sidebar-item__delete"
          title="删除会话"
          @click.stop="$emit('deleteSession', session)"
        >
          <svg width="14" height="14" viewBox="0 0 14 14" fill="currentColor">
            <path d="M4.5 2a.5.5 0 0 0-.5.5v1h-1a.5.5 0 0 0 0 1h1v6.5a1.5 1.5 0 0 0 1.5 1.5h3a1.5 1.5 0 0 0 1.5-1.5v-6.5h1a.5.5 0 0 0 0-1h-1v-1a.5.5 0 0 0-.5-.5h-5zM5 3.5h4v1H5v-1zm0 2h.5v5H5v-5zm1.5 0h.5v5h-.5v-5zm1.5 0H8.5v5H8v-5z" />
          </svg>
        </span>
      </button>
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
        <svg width="18" height="18" viewBox="0 0 18 18" fill="currentColor">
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
            定要删除会话 <strong>{{ deleteTarget?.title }}</strong> 吗？此操作不可撤销。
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
import type { SessionItem } from '../composables/useSessionList'
import type { GroupItem } from '../composables/useGroupList'

defineProps<{
  sessions: SessionItem[]
  currentSessionId?: string
  searchQuery: string
  loading: boolean
  collapsed: boolean
  showDeleteConfirm: boolean
  deleteTarget: SessionItem | null
  deleting: boolean
  groups?: GroupItem[]
}>()

defineEmits<{
  toggleCollapsed: []
  createSession: []
  'update:searchQuery': [value: string]
  navigate: [id: string]
  deleteSession: [session: SessionItem]
  cancelDelete: []
  confirmDelete: []
  startGroup: [groupId: string]
}>()
</script>

<style scoped>
.session-sidebar {
  width: 260px;
  min-width: 0;
  height: 100%;
  display: flex;
  flex-direction: column;
  border-right: 1px solid var(--border-weak-base, #e5e5e5);
  background: var(--surface-strong, #fff);
  transition: width 0.2s ease;
  overflow: hidden;
}

.session-sidebar.collapsed {
  width: 48px;
}

.sidebar-header {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 12px;
  border-bottom: 1px solid var(--border-weak-base, #e5e5e5);
  min-height: 44px;
}

.sidebar-header__title {
  flex: 1;
  min-width: 0;
  font-size: 14px;
  font-weight: 600;
  color: var(--text-base, #1a1a1a);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.sidebar-header__toggle {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border: 0;
  border-radius: 6px;
  background: transparent;
  color: var(--text-weak, #666);
  cursor: pointer;
  flex-shrink: 0;
  transition: background 0.15s;
}

.sidebar-header__toggle:hover {
  background: var(--background-weaker-base, rgba(0, 0, 0, 0.04));
}

.sidebar-actions {
  padding: 10px 12px;
  border-bottom: 1px solid var(--border-weak-base, #e5e5e5);
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.sidebar-btn--new {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  width: 100%;
  height: 34px;
  border: 1px solid rgba(245, 158, 11, 0.3);
  border-radius: 999px;
  background: rgba(245, 158, 11, 0.06);
  color: #d97706;
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  transition: background 0.15s, border-color 0.15s;
}

.sidebar-btn--new:hover {
  background: rgba(245, 158, 11, 0.12);
  border-color: rgba(245, 158, 11, 0.5);
}

.sidebar-search {
  width: 100%;
  height: 30px;
  padding: 0 10px;
  border: 1px solid var(--border-base, #d1d5db);
  border-radius: 8px;
  background: var(--surface-raised-base, #f9fafb);
  color: var(--text-base, #1a1a1a);
  font-size: 12px;
  outline: none;
  box-sizing: border-box;
  transition: border-color 0.15s;
}

.sidebar-search::placeholder {
  color: var(--text-weaker, #9ca3af);
}

.sidebar-search:focus {
  border-color: var(--border-strong-base, #9ca3af);
  box-shadow: 0 0 0 1px var(--border-strong-base, #9ca3af);
}

.sidebar-groups {
  padding: 8px 8px 4px;
  border-bottom: 1px solid var(--border-weak-base, #e5e5e5);
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.sidebar-groups__title {
  padding: 2px 6px 4px;
  font-size: 11px;
  font-weight: 600;
  color: var(--text-weaker, #9ca3af);
  letter-spacing: 0.04em;
}

.sidebar-group-item {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 7px 10px;
  border-radius: 8px;
  border: 0;
  background: transparent;
  cursor: pointer;
  transition: background 0.15s;
  width: 100%;
  text-align: left;
}

.sidebar-group-item:hover {
  background: rgba(99, 102, 241, 0.08);
}

.sidebar-group-item__name {
  flex: 1;
  min-width: 0;
  font-size: 13px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.sidebar-group-item__badge {
  flex-shrink: 0;
  font-size: 11px;
  color: #6366f1;
  background: rgba(99, 102, 241, 0.1);
  border-radius: 9999px;
  padding: 0 6px;
}

.sidebar-list {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 4px 8px 10px;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.sidebar-list__empty {
  padding: 24px 12px;
  text-align: center;
  font-size: 13px;
  color: var(--text-weaker, #9ca3af);
}

.sidebar-list__loading {
  padding: 24px 12px;
  text-align: center;
  font-size: 13px;
  color: var(--text-weaker, #9ca3af);
}

.sidebar-item {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 7px 10px;
  border-radius: 8px;
  border: 0;
  background: transparent;
  cursor: pointer;
  transition: background 0.15s;
  min-height: 36px;
  position: relative;
  width: 100%;
  text-align: left;
  outline: none;
}

.sidebar-item:focus,
.sidebar-item:focus-visible {
  outline: none;
}

.sidebar-item:hover {
  background: rgba(0, 0, 0, 0.04);
}

.sidebar-item.active {
  background: rgba(245, 158, 11, 0.1);
  color: #d97706;
}

.sidebar-item__title {
  flex: 1;
  min-width: 0;
  font-size: 13px;
  line-height: 1.4;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.sidebar-item.active .sidebar-item__title {
  font-weight: 600;
}

.sidebar-item__delete {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  border: 0;
  border-radius: 6px;
  background: transparent;
  color: var(--text-weaker, #9ca3af);
  cursor: pointer;
  flex-shrink: 0;
  opacity: 0;
  transition: opacity 0.15s, background 0.15s, color 0.15s;
}

.sidebar-item:hover .sidebar-item__delete {
  opacity: 1;
}

.sidebar-item__delete:hover {
  background: rgba(239, 68, 68, 0.1);
  color: #ef4444;
}

/* 删除确认弹窗 */
.sidebar-delete-overlay {
  position: fixed;
  inset: 0;
  background: rgba(0, 0, 0, 0.3);
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 9999;
}

.sidebar-delete-dialog {
  background: #fff;
  border-radius: 12px;
  padding: 20px 24px;
  max-width: 360px;
  width: calc(100% - 32px);
  box-shadow: 0 8px 30px rgba(0, 0, 0, 0.15);
}

.sidebar-delete-dialog__title {
  font-size: 15px;
  font-weight: 600;
  color: #1a1a1a;
  margin: 0 0 6px;
}

.sidebar-delete-dialog__desc {
  font-size: 13px;
  color: #666;
  margin: 0 0 18px;
  line-height: 1.5;
}

.sidebar-delete-dialog__desc strong {
  color: #1a1a1a;
}

.sidebar-delete-dialog__actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

.sidebar-dialog-btn {
  height: 32px;
  padding: 0 14px;
  border-radius: 8px;
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  border: 0;
  transition: background 0.15s;
}

.sidebar-dialog-btn--cancel {
  background: #f3f4f6;
  color: #1a1a1a;
}

.sidebar-dialog-btn--cancel:hover {
  background: rgba(0, 0, 0, 0.06);
}

.sidebar-dialog-btn--danger {
  background: #ef4444;
  color: #fff;
}

.sidebar-dialog-btn--danger:hover {
  background: #dc2626;
}

/* 折叠态 */
.session-sidebar.collapsed .sidebar-header__title,
.session-sidebar.collapsed .sidebar-actions,
.session-sidebar.collapsed .sidebar-groups,
.session-sidebar.collapsed .sidebar-list {
  display: none;
}

.session-sidebar.collapsed .sidebar-header {
  justify-content: center;
  padding: 10px 8px;
}

.sidebar-collapsed-actions {
  display: none;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  padding: 10px 6px;
}

.session-sidebar.collapsed .sidebar-collapsed-actions {
  display: flex;
}

.sidebar-icon-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  border: 0;
  border-radius: 8px;
  background: transparent;
  color: #666;
  cursor: pointer;
  transition: background 0.15s;
}

.sidebar-icon-btn:hover {
  background: rgba(0, 0, 0, 0.04);
}
</style>
