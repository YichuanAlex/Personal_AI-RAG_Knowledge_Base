<script setup lang="ts">
import { ref, computed, watch, onMounted } from 'vue'
import {
  ChevronDown,
  ChevronRight,
  FolderOpen,
  FolderClosed,
  FileText,
  Image,
  Database,
  FileCode2,
  RefreshCw,
} from 'lucide-vue-next'
import { useShellStore } from '@/stores/shell'
import { useWorkspaceStore } from '@/stores/workspace'
import { C } from '@/theme/colors'

const store = useShellStore()
const workspaceStore = useWorkspaceStore()

interface FileNode {
  name: string
  path: string        // 相对于 workspace root 的路径，如 "src/components"
  type: 'dir' | 'file'
  size?: number
  ext?: string
  children?: FileNode[]  // 目录展开后才填充
  loading?: boolean
}

// 根级节点列表
const rootNodes = ref<FileNode[]>([])
const rootLoading = ref(false)
const refreshing = ref(false)

// 当前工作空间名称
const workspaceName = computed(() => {
  const dir = workspaceStore.activeWorkspace
  if (dir === workspaceStore.defaultWorkspace) return '默认工作空间'
  const ws = workspaceStore.workspaces.find(w => w.directory === dir)
  return ws ? ws.name : dir.split('/').pop() || dir
})

// 加载某级目录的子项
async function loadChildren(parentPath: string) {
  const dir = workspaceStore.activeWorkspace || workspaceStore.defaultWorkspace
  const res = await fetch('/api/workspace/file-tree', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ directory: dir, subPath: parentPath }),
  })
  if (!res.ok) throw new Error(`file-tree failed: ${res.status}`)
  const json = await res.json()
  if (json.success && Array.isArray(json.data)) {
    return (json.data as any[]).map(item => ({
      name: item.name,
      path: item.path,
      type: item.type as 'dir' | 'file',
      size: item.size,
      ext: item.ext,
      children: item.type === 'dir' ? undefined : undefined,
      loading: false,
    })) as FileNode[]
  }
  return [] as FileNode[]
}

// 加载根目录
async function loadRoot() {
  rootLoading.value = true
  try {
    rootNodes.value = await loadChildren('')
    // 根级目录默认不展开
  } catch (e) {
    console.error('Failed to load root:', e)
    rootNodes.value = []
  } finally {
    rootLoading.value = false
  }
}

function collectExpandedPaths(nodes: FileNode[]): string[] {
  const paths: string[] = []
  for (const node of nodes) {
    if (node.type === 'dir' && node.children !== undefined) {
      paths.push(node.path)
      paths.push(...collectExpandedPaths(node.children))
    }
  }
  return paths
}

async function expandDirByPath(nodes: FileNode[], targetPath: string): Promise<void> {
  for (const node of nodes) {
    if (node.type !== 'dir') continue
    if (node.path === targetPath) {
      node.loading = true
      try {
        node.children = await loadChildren(node.path)
      } catch (e) {
        console.error('Failed to reload dir:', targetPath, e)
        node.children = []
      } finally {
        node.loading = false
      }
      return
    }
    const prefix = node.path ? `${node.path}/` : ''
    if (targetPath.startsWith(prefix) && targetPath !== node.path) {
      if (node.children === undefined) {
        node.loading = true
        try {
          node.children = await loadChildren(node.path)
        } catch (e) {
          console.error('Failed to load dir:', node.path, e)
          node.children = []
        } finally {
          node.loading = false
        }
      }
      if (node.children) {
        await expandDirByPath(node.children, targetPath)
      }
      return
    }
  }
}

/** 刷新文件树，保留当前已展开的目录 */
async function refreshTree() {
  if (refreshing.value || rootLoading.value) return
  refreshing.value = true
  const expandedPaths = collectExpandedPaths(rootNodes.value)
  try {
    rootNodes.value = await loadChildren('')
    for (const path of expandedPaths) {
      await expandDirByPath(rootNodes.value, path)
    }
  } catch (e) {
    console.error('Failed to refresh file tree:', e)
    rootNodes.value = []
  } finally {
    refreshing.value = false
  }
}

// 展开/折叠目录 — 懒加载子项
async function toggleDir(node: FileNode) {
  if (node.type !== 'dir') return

  if (node.children !== undefined) {
    // 已加载过，直接折叠
    node.children = undefined
    return
  }

  // 懒加载子项
  node.loading = true
  try {
    node.children = await loadChildren(node.path)
  } catch (e) {
    console.error('Failed to load children:', e)
    node.children = []
  } finally {
    node.loading = false
  }
}

// workspace 变化时重新加载根目录
watch(() => workspaceStore.activeWorkspace, () => {
  loadRoot()
})

onMounted(() => {
  loadRoot()
})

// 文件图标
function getFileIcon(node: FileNode) {
  if (node.type === 'dir') {
    return node.children !== undefined ? FolderOpen : FolderClosed
  }
  const ext = node.ext || ''
  if (['png', 'jpg', 'jpeg', 'gif', 'svg', 'webp', 'ico'].includes(ext)) return Image
  if (['db', 'sqlite', 'sql'].includes(ext)) return Database
  if (['js', 'ts', 'vue', 'jsx', 'tsx', 'py', 'java', 'json', 'xml', 'yaml', 'yml', 'toml', 'properties', 'md', 'txt'].includes(ext)) return FileCode2
  return FileText
}

// 递归扁平化可见节点（只展开有 children 的目录）
function flattenVisible(nodes: FileNode[], depth: number): { node: FileNode, depth: number }[] {
  const result: { node: FileNode, depth: number }[] = []
  for (const node of nodes) {
    result.push({ node, depth })
    if (node.type === 'dir' && node.children !== undefined) {
      result.push(...flattenVisible(node.children, depth + 1))
    }
  }
  return result
}

const visibleList = computed(() => flattenVisible(rootNodes.value, 0))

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
          工作空间 - {{ workspaceName }}
        </span>
        <button
          v-if="store.isRightSidebarOpen"
          type="button"
          class="sidebar-refresh-btn"
          title="刷新文件树"
          :disabled="refreshing || rootLoading"
          @click="refreshTree"
        >
          <RefreshCw
            :size="14"
            :class="{ 'sidebar-refresh-spin': refreshing }"
            :style="{ color: C.textFaint }"
          />
        </button>
      </div>

      <!-- File tree -->
      <div v-if="store.isRightSidebarOpen" class="scroll-area">
        <div v-if="rootLoading" class="tree-status" :style="{ color: C.textFaint }">
          加载中...
        </div>
        <div v-else-if="visibleList.length === 0" class="tree-status" :style="{ color: C.textFaint }">
          无文件
        </div>
        <div v-else class="tree-list">
          <div
            v-for="item in visibleList"
            :key="item.node.path"
            class="tree-row"
            :style="{ paddingLeft: 8 + item.depth * 16 + 'px' }"
          >
            <!-- 目录行 -->
            <button
              v-if="item.node.type === 'dir'"
              class="tree-row-btn"
              @click="toggleDir(item.node)"
            >
              <ChevronDown v-if="item.node.children !== undefined" :size="10" :style="{ color: C.textFaint }" />
              <ChevronRight v-else :size="10" :style="{ color: C.textFaint }" />
              <component :is="getFileIcon(item.node)" :size="13" :style="{ color: C.textMute }" />
              <span class="tree-row-name" :style="{ color: C.textMute }">{{ item.node.name }}</span>
              <span v-if="item.node.loading" class="tree-row-loading" :style="{ color: C.textFaint }">...</span>
            </button>

            <!-- 文件行 -->
            <div v-else class="tree-row-file">
              <component :is="getFileIcon(item.node)" :size="13" :style="{ color: C.textMute }" />
              <span class="tree-row-name" :style="{ color: C.textMute }">{{ item.node.name }}</span>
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
  gap: 4px;
  padding: 0 4px;
  margin-bottom: 12px;
  min-width: 0;
}

.sidebar-refresh-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  border: none;
  border-radius: 4px;
  background: none;
  cursor: pointer;
  flex-shrink: 0;
  transition: background 0.15s;
}

.sidebar-refresh-btn:hover:not(:disabled) {
  background: rgba(24, 33, 22, 0.06);
}

.sidebar-refresh-btn:disabled {
  cursor: not-allowed;
  opacity: 0.5;
}

.sidebar-refresh-spin {
  animation: sidebar-refresh-spin 0.8s linear infinite;
}

@keyframes sidebar-refresh-spin {
  from { transform: rotate(0deg); }
  to { transform: rotate(360deg); }
}

.sidebar-title {
  font-size: 13px;
  font-weight: 600;
  font-family: var(--lx-font-body);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  flex: 1;
}

.scroll-area {
  flex: 1;
  overflow-y: auto;
  scrollbar-width: none;
}
.scroll-area::-webkit-scrollbar { display: none; }

.tree-status {
  padding: 8px 12px;
  font-size: 13px;
  font-family: var(--lx-font-body);
}

.tree-list {
  display: flex;
  flex-direction: column;
}

.tree-row {
  margin-bottom: 1px;
}

.tree-row-btn {
  display: flex;
  align-items: center;
  gap: 4px;
  height: 26px;
  width: 100%;
  border-radius: 4px;
  padding: 0 4px;
  cursor: pointer;
  border: none;
  background: none;
  transition: background 0.15s;
  text-align: left;
}

.tree-row-btn:hover {
  background: rgba(24, 33, 22, 0.06);
}

.tree-row-file {
  display: flex;
  align-items: center;
  gap: 4px;
  height: 26px;
  border-radius: 4px;
  padding: 0 4px;
}

.tree-row-file:hover {
  background: rgba(24, 33, 22, 0.06);
}

.tree-row-name {
  font-size: 12px;
  font-family: var(--lx-font-body);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  flex: 1;
  min-width: 0;
}

.tree-row-loading {
  font-size: 10px;
  font-family: var(--lx-font-body);
}
</style>
