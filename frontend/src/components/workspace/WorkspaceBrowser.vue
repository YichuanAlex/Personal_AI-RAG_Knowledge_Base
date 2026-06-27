<script setup lang="ts">
import { ref, computed, watch, onMounted } from 'vue'
import {
  ChevronDown,
  ChevronRight,
  FolderOpen,
  FolderClosed,
  FileCode2,
  RefreshCw,
  X,
  Search,
} from 'lucide-vue-next'
import { useWorkspaceStore } from '@/stores/workspace'
import { useRightWorkspaceStore } from '@/stores/rightWorkspace'
import { C } from '@/theme/colors'

const workspaceStore = useWorkspaceStore()
const rightWorkspace = useRightWorkspaceStore()

interface FileNode {
  name: string
  path: string
  type: 'dir' | 'file'
  size?: number
  ext?: string
  children?: FileNode[]
  loading?: boolean
}

const rootNodes = ref<FileNode[]>([])
const rootLoading = ref(false)
const refreshing = ref(false)
const filterText = ref('')

const workspaceName = computed(() => {
  const dir = workspaceStore.activeWorkspace
  if (dir === workspaceStore.defaultWorkspace) return '默认工作空间'
  const ws = workspaceStore.workspaces.find((w) => w.directory === dir)
  return ws ? ws.name : dir.split('/').pop() || dir
})

async function loadChildren(parentPath: string): Promise<FileNode[]> {
  const dir = workspaceStore.activeWorkspace || workspaceStore.defaultWorkspace
  const res = await fetch('/api/workspace/file-tree', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ directory: dir, subPath: parentPath }),
  })
  if (!res.ok) throw new Error(`file-tree failed: ${res.status}`)
  const json = await res.json()
  if (json.success && Array.isArray(json.data)) {
    return (json.data as any[]).map((item) => ({
      name: item.name,
      path: item.path,
      type: item.type as 'dir' | 'file',
      size: item.size,
      ext: item.ext,
      loading: false,
    })) as FileNode[]
  }
  return []
}

async function loadRoot() {
  rootLoading.value = true
  try {
    rootNodes.value = await loadChildren('')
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
      if (node.children) await expandDirByPath(node.children, targetPath)
      return
    }
  }
}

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

async function toggleDir(node: FileNode) {
  if (node.type !== 'dir') return
  if (node.children !== undefined) {
    node.children = undefined
    return
  }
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

function onFileClick(node: FileNode) {
  if (node.type !== 'file') return
  rightWorkspace.openViewer({ path: node.path, name: node.name })
}

watch(() => workspaceStore.activeWorkspace, () => loadRoot())
onMounted(() => loadRoot())

function dirIcon(node: FileNode) {
  return node.children !== undefined ? FolderOpen : FolderClosed
}

function flattenVisible(nodes: FileNode[], depth: number): { node: FileNode; depth: number }[] {
  const result: { node: FileNode; depth: number }[] = []
  for (const node of nodes) {
    result.push({ node, depth })
    if (node.type === 'dir' && node.children !== undefined) {
      result.push(...flattenVisible(node.children, depth + 1))
    }
  }
  return result
}

/** 搜索时扁平化全部文件（含未展开目录）按名称过滤 */
function flattenAllFiles(nodes: FileNode[]): FileNode[] {
  const out: FileNode[] = []
  for (const node of nodes) {
    if (node.type === 'file') out.push(node)
    else if (node.children) out.push(...flattenAllFiles(node.children))
  }
  return out
}

const isFiltering = computed(() => filterText.value.trim().length > 0)

const treeList = computed(() => flattenVisible(rootNodes.value, 0))

const filterResults = computed<FileNode[]>(() => {
  const q = filterText.value.trim().toLowerCase()
  if (!q) return []
  return flattenAllFiles(rootNodes.value).filter((n) => n.name.toLowerCase().includes(q))
})

const selectedPath = computed(() => rightWorkspace.viewerFile?.path ?? '')
</script>

<template>
  <div class="workspace-browser">
    <!-- Header -->
    <div class="wb-header">
      <span class="wb-title" :style="{ color: C.text }">工作空间</span>
      <span class="wb-sub" :style="{ color: C.textFaint }">{{ workspaceName }}</span>
      <div class="wb-actions">
        <button
          type="button"
          class="wb-icon-btn"
          title="刷新"
          :disabled="refreshing || rootLoading"
          @click="refreshTree"
        >
          <RefreshCw :size="13" :class="{ 'wb-spin': refreshing }" :style="{ color: C.textFaint }" />
        </button>
        <button type="button" class="wb-icon-btn" title="关闭" @click="rightWorkspace.closeBrowser()">
          <X :size="14" :style="{ color: C.textFaint }" />
        </button>
      </div>
    </div>

    <!-- 搜索框 -->
    <div class="wb-search" :style="{ background: C.panelAlt, borderColor: C.border }">
      <Search :size="12" :style="{ color: C.textFaint }" />
      <input
        v-model="filterText"
        type="text"
        class="wb-search-input"
        placeholder="Filter files..."
        :style="{ color: C.text }"
      />
      <button
        v-if="filterText"
        type="button"
        class="wb-search-clear"
        title="清除"
        @click="filterText = ''"
      >
        <X :size="11" :style="{ color: C.textFaint }" />
      </button>
    </div>

    <!-- 文件列表 -->
    <div class="wb-scroll">
      <div v-if="rootLoading" class="wb-status" :style="{ color: C.textFaint }">加载中...</div>
      <div v-else-if="isFiltering && filterResults.length === 0" class="wb-status" :style="{ color: C.textFaint }">
        无匹配文件
      </div>
      <div v-else-if="!isFiltering && treeList.length === 0" class="wb-status" :style="{ color: C.textFaint }">
        无文件
      </div>

      <!-- 搜索结果：扁平文件列表 -->
      <div v-else-if="isFiltering" class="wb-list">
        <button
          v-for="node in filterResults"
          :key="node.path"
          class="wb-row-file"
          :class="{ 'wb-row-file--active': node.path === selectedPath }"
          @click="onFileClick(node)"
        >
          <FileCode2 :size="13" :style="{ color: C.textMute }" />
          <span class="wb-row-name" :style="{ color: C.textDim }">{{ node.name }}</span>
        </button>
      </div>

      <!-- 树形列表 -->
      <div v-else class="wb-list">
        <div
          v-for="item in treeList"
          :key="item.node.path"
          class="wb-row"
          :style="{ paddingLeft: 6 + item.depth * 14 + 'px' }"
        >
          <button
            v-if="item.node.type === 'dir'"
            class="wb-row-btn"
            @click="toggleDir(item.node)"
          >
            <ChevronDown
              v-if="item.node.children !== undefined"
              :size="10"
              :style="{ color: C.textFaint }"
            />
            <ChevronRight v-else :size="10" :style="{ color: C.textFaint }" />
            <component :is="dirIcon(item.node)" :size="13" :style="{ color: C.textMute }" />
            <span class="wb-row-name" :style="{ color: C.textMute }">{{ item.node.name }}</span>
            <span v-if="item.node.loading" class="wb-row-loading" :style="{ color: C.textFaint }">...</span>
          </button>

          <button
            v-else
            class="wb-row-file"
            :class="{ 'wb-row-file--active': item.node.path === selectedPath }"
            @click="onFileClick(item.node)"
          >
            <FileCode2 :size="13" :style="{ color: C.textMute }" />
            <span class="wb-row-name" :style="{ color: C.textDim }">{{ item.node.name }}</span>
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.workspace-browser {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
}
.wb-header {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 0 4px 10px;
  min-height: 36px;
  min-width: 0;
  flex-shrink: 0;
}
.wb-title {
  font-size: 13px;
  font-weight: 600;
  font-family: var(--lx-font-body);
  flex-shrink: 0;
}
.wb-sub {
  font-size: 11px;
  font-family: var(--lx-font-body);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  flex: 1;
  min-width: 0;
}
.wb-actions {
  display: flex;
  align-items: center;
  gap: 2px;
  flex-shrink: 0;
}
.wb-icon-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  border: none;
  border-radius: 4px;
  background: none;
  cursor: pointer;
  transition: background 0.15s;
}
.wb-icon-btn:hover:not(:disabled) {
  background: rgba(24, 33, 22, 0.06);
}
.wb-icon-btn:disabled {
  cursor: not-allowed;
  opacity: 0.5;
}
.wb-spin {
  animation: wb-spin 0.8s linear infinite;
}
@keyframes wb-spin {
  from { transform: rotate(0deg); }
  to { transform: rotate(360deg); }
}

.wb-search {
  display: flex;
  align-items: center;
  gap: 6px;
  height: 28px;
  padding: 0 8px;
  margin-bottom: 8px;
  border-radius: 6px;
  border: 1px solid transparent;
  flex-shrink: 0;
  transition: border-color 0.15s;
}
.wb-search:focus-within {
  border-color: var(--lx-accent, #1f8f63);
}
.wb-search-input {
  flex: 1;
  min-width: 0;
  border: none;
  outline: none;
  background: transparent;
  font-size: 12px;
  font-family: var(--lx-font-body);
}
.wb-search-input::placeholder {
  color: var(--lx-text-mute, #7A8576);
}
.wb-search-clear {
  display: flex;
  align-items: center;
  justify-content: center;
  border: none;
  background: none;
  cursor: pointer;
  padding: 0;
}

.wb-scroll {
  flex: 1;
  overflow-y: auto;
  scrollbar-width: thin;
  min-height: 0;
}
.wb-scroll::-webkit-scrollbar { width: 6px; }
.wb-scroll::-webkit-scrollbar-thumb {
  background: rgba(24, 33, 22, 0.12);
  border-radius: 3px;
}
.wb-status {
  padding: 8px 12px;
  font-size: 12px;
  font-family: var(--lx-font-body);
}
.wb-list {
  display: flex;
  flex-direction: column;
}
.wb-row {
  margin-bottom: 1px;
}
.wb-row-btn,
.wb-row-file {
  display: flex;
  align-items: center;
  gap: 6px;
  height: 26px;
  width: 100%;
  border-radius: 5px;
  padding: 0 6px;
  cursor: pointer;
  border: none;
  background: none;
  transition: background 0.15s;
  text-align: left;
}
.wb-row-btn:hover,
.wb-row-file:hover {
  background: rgba(24, 33, 22, 0.05);
}
.wb-row-file--active {
  background: rgba(24, 33, 22, 0.09);
}
.wb-row-file--active:hover {
  background: rgba(24, 33, 22, 0.12);
}
.wb-row-name {
  font-size: 12px;
  font-family: var(--lx-font-body);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  flex: 1;
  min-width: 0;
}
.wb-row-loading {
  font-size: 10px;
  font-family: var(--lx-font-body);
}
</style>
