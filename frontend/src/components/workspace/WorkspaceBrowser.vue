<script setup lang="ts">
import { ref, computed, watch, onMounted, onBeforeUnmount } from 'vue'
import { useRoute } from 'vue-router'
import {
  ChevronDown,
  ChevronRight,
  FolderOpen,
  FolderClosed,
  FileCode2,
  RefreshCw,
  X,
  Search,
  ArrowUpDown,
  Check,
  Pencil,
} from 'lucide-vue-next'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useWorkspaceStore } from '@/stores/workspace'
import { useRightWorkspaceStore } from '@/stores/rightWorkspace'
import { useSessionViewDirectory } from '@/composables/useActiveSessionId'
import { C } from '@/theme/colors'
import { buildWorkspaceDragPayload, WORKSPACE_NODE_DRAG_MIME } from 'agentrt-chat'

const workspaceStore = useWorkspaceStore()
const rightWorkspace = useRightWorkspaceStore()
const route = useRoute()
const viewDirectory = useSessionViewDirectory()

interface WorkspaceBrowseOption {
  directory: string
  label: string
}

function labelForDirectory(dir: string): string {
  if (dir === workspaceStore.defaultWorkspace) return '默认工作空间'
  const ws = workspaceStore.workspaces.find((w) => w.directory === dir)
  if (ws?.name) return ws.name
  if (dir.startsWith('agent-')) return dir.slice('agent-'.length)
  return dir.split('/').pop() || dir
}

/** 会话页默认目录；非会话页用 sidebar 当前工作空间 */
const defaultBrowseDirectory = computed(() => {
  if (route.path.startsWith('/session') && viewDirectory.value) {
    return viewDirectory.value
  }
  return workspaceStore.activeWorkspace || workspaceStore.defaultWorkspace
})

/** 浏览面板内可选的工作空间列表（去重） */
const workspaceBrowseOptions = computed<WorkspaceBrowseOption[]>(() => {
  const seen = new Set<string>()
  const options: WorkspaceBrowseOption[] = []
  const push = (directory: string | undefined | null) => {
    const dir = (directory || '').trim()
    if (!dir || seen.has(dir)) return
    seen.add(dir)
    options.push({ directory: dir, label: labelForDirectory(dir) })
  }
  if (route.path.startsWith('/session') && viewDirectory.value) {
    push(viewDirectory.value)
  }
  push(workspaceStore.defaultWorkspace)
  for (const ws of workspaceStore.workspaces) {
    push(ws.directory)
  }
  push(workspaceStore.activeWorkspace)
  return options
})

const showWorkspacePicker = computed(() => workspaceBrowseOptions.value.length > 1)

/** 用户在浏览面板内手动切换的工作空间；会话切换时重置 */
const browseDirectoryOverride = ref<string | null>(null)
const workspaceMenuOpen = ref(false)
const workspaceMenuWrapRef = ref<HTMLElement | null>(null)

const browseDirectory = computed(
  () => browseDirectoryOverride.value ?? defaultBrowseDirectory.value,
)

watch(defaultBrowseDirectory, () => {
  browseDirectoryOverride.value = null
})

const workspaceName = computed(() => labelForDirectory(browseDirectory.value))

function selectBrowseDirectory(directory: string) {
  browseDirectoryOverride.value = directory
  workspaceMenuOpen.value = false
}

interface FileNode {
  name: string
  path: string
  type: 'dir' | 'file'
  size?: number
  ext?: string
  mtime?: number
  children?: FileNode[]
  loading?: boolean
}

type SortMode = 'name-asc' | 'name-desc' | 'mtime-asc' | 'mtime-desc'

const SORT_LS_KEY = 'lx-workspace-sort-mode'
const SORT_LABELS: Record<SortMode, string> = {
  'name-asc': '名称 A→Z',
  'name-desc': '名称 Z→A',
  'mtime-asc': '修改时间 正序',
  'mtime-desc': '修改时间 倒序',
}

function loadSortMode(): SortMode {
  try {
    const raw = localStorage.getItem(SORT_LS_KEY)
    if (raw && Object.prototype.hasOwnProperty.call(SORT_LABELS, raw)) return raw as SortMode
  } catch { /* ignore */ }
  return 'name-asc'
}

function saveSortMode(m: SortMode) {
  try { localStorage.setItem(SORT_LS_KEY, m) } catch { /* ignore */ }
}

const rootNodes = ref<FileNode[]>([])
const rootLoading = ref(false)
const refreshing = ref(false)
const filterText = ref('')
const sortMode = ref<SortMode>(loadSortMode())
const sortMenuOpen = ref(false)

async function loadChildren(parentPath: string): Promise<FileNode[]> {
  const dir = browseDirectory.value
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
      mtime: item.mtime,
      loading: false,
    })) as FileNode[]
  }
  return []
}

/** 当前排序模式下的比较器：目录恒在文件前，再按键/方向排序 */
function sortCmp(a: FileNode, b: FileNode): number {
  const aDir = a.type === 'dir'
  const bDir = b.type === 'dir'
  if (aDir !== bDir) return aDir ? -1 : 1
  const mode = sortMode.value
  let r = 0
  if (mode === 'name-asc') r = a.name.localeCompare(b.name, 'zh-Hans-CN', { numeric: true })
  else if (mode === 'name-desc') r = b.name.localeCompare(a.name, 'zh-Hans-CN', { numeric: true })
  else if (mode === 'mtime-asc') r = (a.mtime ?? 0) - (b.mtime ?? 0)
  else r = (b.mtime ?? 0) - (a.mtime ?? 0) // mtime-desc
  // 同键同值时回退名称稳定排序
  if (r === 0) r = a.name.localeCompare(b.name, 'zh-Hans-CN', { numeric: true })
  return r
}

/** 返回按当前排序模式排序后的新数组（不改动入参） */
function sortNodes(nodes: FileNode[]): FileNode[] {
  return [...nodes].sort(sortCmp)
}

/** 排序模式变更后，对已加载的每一层重新排序 */
function reapplySortAll() {
  rootNodes.value = sortNodes(rootNodes.value)
  function walk(nodes: FileNode[]) {
    for (const n of nodes) {
      if (n.type === 'dir' && n.children) {
        n.children = sortNodes(n.children)
        walk(n.children)
      }
    }
  }
  walk(rootNodes.value)
}

watch(sortMode, (m) => {
  saveSortMode(m)
  reapplySortAll()
})

async function loadRoot() {
  rootLoading.value = true
  try {
    rootNodes.value = sortNodes(await loadChildren(''))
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
        node.children = sortNodes(await loadChildren(node.path))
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
          node.children = sortNodes(await loadChildren(node.path))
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
    rootNodes.value = sortNodes(await loadChildren(''))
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
    node.children = sortNodes(await loadChildren(node.path))
  } catch (e) {
    console.error('Failed to load children:', e)
    node.children = []
  } finally {
    node.loading = false
  }
}

function onFileClick(node: FileNode) {
  if (node.type !== 'file') return
  rightWorkspace.openViewer({
    path: node.path,
    name: node.name,
    directory: browseDirectory.value,
  })
}

/** 工作空间内相对路径 → 绝对路径（拖拽 payload 用绝对路径，AI 无歧义）。 */
function absolutePath(node: FileNode): string {
  const dir = browseDirectory.value
  if (!dir) return node.path
  const base = dir.endsWith('/') ? dir.slice(0, -1) : dir
  return node.path ? `${base}/${node.path}` : base
}

function onNodeDragStart(e: DragEvent, node: FileNode) {
  if (!e.dataTransfer) return
  e.dataTransfer.effectAllowed = 'copy'
  e.dataTransfer.setData(
    WORKSPACE_NODE_DRAG_MIME,
    buildWorkspaceDragPayload({ path: absolutePath(node), name: node.name, type: node.type }),
  )
}

const deletingPath = ref<string | null>(null)
const renamingPath = ref<string | null>(null)

interface ContextMenuState {
  x: number
  y: number
  node: FileNode
}

const contextMenu = ref<ContextMenuState | null>(null)

const contextMenuStyle = computed(() => {
  if (!contextMenu.value) return {}
  const menuW = 140
  const menuH = 72
  const pad = 8
  let x = contextMenu.value.x
  let y = contextMenu.value.y
  if (typeof window !== 'undefined') {
    x = Math.min(x, window.innerWidth - menuW - pad)
    y = Math.min(y, window.innerHeight - menuH - pad)
    x = Math.max(pad, x)
    y = Math.max(pad, y)
  }
  return { left: `${x}px`, top: `${y}px` }
})

function openContextMenu(e: MouseEvent, node: FileNode) {
  e.preventDefault()
  e.stopPropagation()
  contextMenu.value = { x: e.clientX, y: e.clientY, node }
}

function closeContextMenu() {
  contextMenu.value = null
}

function onContextMenuRename() {
  const node = contextMenu.value?.node
  closeContextMenu()
  if (node) void confirmRename(node)
}

function onContextMenuDelete() {
  const node = contextMenu.value?.node
  closeContextMenu()
  if (node) void confirmDelete(node)
}

async function confirmRename(node: FileNode) {
  const kind = node.type === 'dir' ? '文件夹' : '文件'
  let newName: string
  try {
    const result = await ElMessageBox.prompt(
      `请输入新的${kind}名称`,
      '重命名',
      {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        inputValue: node.name,
        inputValidator: (value) => {
          const t = (value || '').trim()
          if (!t) return '名称不能为空'
          if (t.includes('/') || t.includes('\\')) return '名称不能包含路径分隔符'
          if (t === node.name) return '名称未变更'
          return true
        },
      },
    )
    newName = (result.value || '').trim()
  } catch {
    return
  }
  renamingPath.value = node.path
  try {
    const dir = browseDirectory.value
    const res = await fetch('/api/workspace/file-rename', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ directory: dir, subPath: node.path, newName }),
    })
    const json = await res.json()
    if (!res.ok || !json.success) {
      throw new Error(json.message || `重命名失败: ${res.status}`)
    }
    const data = json.data || {}
    const nextPath = typeof data.path === 'string' ? data.path : node.path
    const nextName = typeof data.name === 'string' ? data.name : newName
    if (rightWorkspace.viewerFile?.path === node.path) {
      rightWorkspace.openViewer({ path: nextPath, name: nextName, directory: dir })
    }
    await refreshTree()
    ElMessage.success(`已重命名为「${nextName}」`)
  } catch (e: any) {
    ElMessage.error(e?.message || '重命名失败')
  } finally {
    renamingPath.value = null
  }
}

async function confirmDelete(node: FileNode) {
  const kind = node.type === 'dir' ? '文件夹' : '文件'
  try {
    await ElMessageBox.confirm(
      `确定删除${kind}「${node.name}」吗？该操作会从磁盘物理删除，不可恢复。`,
      '删除确认',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  deletingPath.value = node.path
  try {
    const dir = browseDirectory.value
    const res = await fetch('/api/workspace/file-delete', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ directory: dir, subPath: node.path }),
    })
    const json = await res.json()
    if (!res.ok || !json.success) {
      throw new Error(json.message || `删除失败: ${res.status}`)
    }
    if (rightWorkspace.viewerFile?.path === node.path) {
      rightWorkspace.closeViewer()
    }
    await refreshTree()
    ElMessage.success(`已删除「${node.name}」`)
  } catch (e: any) {
    ElMessage.error(e?.message || '删除失败')
  } finally {
    deletingPath.value = null
  }
}

watch(browseDirectory, () => loadRoot())
onMounted(() => loadRoot())

// 外部（如 write_begin 文件创建回调）通过 store.refreshBrowser() 触发刷新
watch(
  () => rightWorkspace.browserRefreshTick,
  (tick) => {
    if (tick > 0) void refreshTree()
  },
)

// 排序 / 工作空间菜单：点击外部关闭
const sortWrapRef = ref<HTMLElement | null>(null)
function onWindowPointerDown(e: PointerEvent) {
  const target = e.target
  if (!(target instanceof Node)) return
  if (sortMenuOpen.value && sortWrapRef.value && !sortWrapRef.value.contains(target)) {
    sortMenuOpen.value = false
  }
  if (workspaceMenuOpen.value && workspaceMenuWrapRef.value && !workspaceMenuWrapRef.value.contains(target)) {
    workspaceMenuOpen.value = false
  }
}
watch([sortMenuOpen, workspaceMenuOpen], ([sortOpen, wsOpen]) => {
  if (sortOpen || wsOpen) window.addEventListener('pointerdown', onWindowPointerDown)
  else window.removeEventListener('pointerdown', onWindowPointerDown)
})
onBeforeUnmount(() => window.removeEventListener('pointerdown', onWindowPointerDown))

function onContextMenuDismiss(e: Event) {
  if (!contextMenu.value) return
  const target = e.target
  if (target instanceof Node) {
    const menuEl = document.querySelector('.wb-ctx-menu')
    if (menuEl && menuEl.contains(target)) return
  }
  closeContextMenu()
}

watch(contextMenu, (open) => {
  if (open) {
    window.addEventListener('pointerdown', onContextMenuDismiss, true)
    window.addEventListener('scroll', closeContextMenu, true)
    window.addEventListener('keydown', onContextMenuKeydown)
  } else {
    window.removeEventListener('pointerdown', onContextMenuDismiss, true)
    window.removeEventListener('scroll', closeContextMenu, true)
    window.removeEventListener('keydown', onContextMenuKeydown)
  }
})

function onContextMenuKeydown(e: KeyboardEvent) {
  if (e.key === 'Escape') closeContextMenu()
}

onBeforeUnmount(() => {
  window.removeEventListener('pointerdown', onContextMenuDismiss, true)
  window.removeEventListener('scroll', closeContextMenu, true)
  window.removeEventListener('keydown', onContextMenuKeydown)
})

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
      <div
        v-if="showWorkspacePicker"
        ref="workspaceMenuWrapRef"
        class="wb-workspace-picker"
      >
        <button
          type="button"
          class="wb-sub-btn"
          :style="{ color: C.textFaint }"
          :title="'切换工作空间：' + workspaceName"
          @click="workspaceMenuOpen = !workspaceMenuOpen"
        >
          <span class="wb-sub">{{ workspaceName }}</span>
          <ChevronDown
            :size="12"
            class="wb-sub-chevron"
            :class="{ 'wb-sub-chevron--open': workspaceMenuOpen }"
            :style="{ color: C.textFaint }"
          />
        </button>
        <div
          v-if="workspaceMenuOpen"
          class="wb-sort-menu wb-workspace-menu"
          :style="{ background: C.panel, borderColor: C.border }"
        >
          <button
            v-for="opt in workspaceBrowseOptions"
            :key="opt.directory"
            type="button"
            class="wb-sort-item"
            :class="{ 'wb-sort-item--active': opt.directory === browseDirectory }"
            :style="{ color: opt.directory === browseDirectory ? C.text : C.textDim }"
            @click="selectBrowseDirectory(opt.directory)"
          >
            <span class="wb-sort-label">{{ opt.label }}</span>
            <Check v-if="opt.directory === browseDirectory" :size="12" :style="{ color: C.accent }" />
          </button>
        </div>
      </div>
      <span v-else class="wb-sub" :style="{ color: C.textFaint }">{{ workspaceName }}</span>
      <div class="wb-actions">
        <div ref="sortWrapRef" class="wb-sort">
          <button
            type="button"
            class="wb-icon-btn"
            :title="`排序：${SORT_LABELS[sortMode]}`"
            @click="sortMenuOpen = !sortMenuOpen"
          >
            <ArrowUpDown :size="13" :style="{ color: C.textFaint }" />
          </button>
          <div v-if="sortMenuOpen" class="wb-sort-menu" :style="{ background: C.panel, borderColor: C.border }">
            <button
              v-for="mode in (['name-asc','name-desc','mtime-asc','mtime-desc'] as SortMode[])"
              :key="mode"
              type="button"
              class="wb-sort-item"
              :class="{ 'wb-sort-item--active': sortMode === mode }"
              :style="{ color: sortMode === mode ? C.text : C.textDim }"
              @click="sortMode = mode; sortMenuOpen = false"
            >
              <span class="wb-sort-label">{{ SORT_LABELS[mode] }}</span>
              <Check v-if="sortMode === mode" :size="12" :style="{ color: C.accent }" />
            </button>
          </div>
        </div>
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
        <div
          v-for="node in filterResults"
          :key="node.path"
          class="wb-row"
        >
          <div
            class="wb-row-inner"
            draggable="true"
            @dragstart="onNodeDragStart($event, node)"
            @contextmenu="openContextMenu($event, node)"
          >
            <button
              class="wb-row-file"
              :class="{ 'wb-row-file--active': node.path === selectedPath }"
              @click="onFileClick(node)"
            >
              <FileCode2 :size="13" :style="{ color: C.textMute }" />
              <span class="wb-row-name" :style="{ color: C.textDim }">{{ node.name }}</span>
            </button>
          </div>
        </div>
      </div>

      <!-- 树形列表 -->
      <div v-else class="wb-list">
        <div
          v-for="item in treeList"
          :key="item.node.path"
          class="wb-row"
          :style="{ paddingLeft: 6 + item.depth * 14 + 'px' }"
        >
          <div
            class="wb-row-inner"
            draggable="true"
            @dragstart="onNodeDragStart($event, item.node)"
            @contextmenu="openContextMenu($event, item.node)"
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

    <Teleport to="body">
      <div
        v-if="contextMenu"
        class="wb-ctx-menu"
        :style="{ ...contextMenuStyle, background: C.panel, borderColor: C.border }"
        role="menu"
        @contextmenu.prevent
      >
        <button
          type="button"
          class="wb-ctx-item"
          role="menuitem"
          :disabled="renamingPath === contextMenu.node.path || deletingPath === contextMenu.node.path"
          :style="{ color: C.textDim }"
          @click="onContextMenuRename"
        >
          <Pencil :size="13" :style="{ color: C.textMute }" />
          <span>重命名</span>
        </button>
        <button
          type="button"
          class="wb-ctx-item wb-ctx-item--danger"
          role="menuitem"
          :disabled="deletingPath === contextMenu.node.path || renamingPath === contextMenu.node.path"
          @click="onContextMenuDelete"
        >
          <span>删除</span>
        </button>
      </div>
    </Teleport>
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
  padding: 0 4px var(--lx-col-header-pb);
  min-height: calc(var(--lx-col-header-row-h) + var(--lx-col-header-pb));
  box-sizing: border-box;
  min-width: 0;
  flex-shrink: 0;
}
.wb-title {
  font-size: var(--lx-col-header-title-size);
  font-weight: var(--lx-col-header-title-weight);
  line-height: var(--lx-col-header-title-lh);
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
.wb-workspace-picker {
  position: relative;
  flex: 1;
  min-width: 0;
  display: flex;
}
.wb-sub-btn {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  flex: 1;
  min-width: 0;
  padding: 2px 4px;
  margin: -2px -4px;
  border: none;
  border-radius: 6px;
  background: none;
  cursor: pointer;
  text-align: left;
  transition: background 0.15s;
}
.wb-sub-btn:hover {
  background: rgba(24, 33, 22, 0.06);
}
.wb-sub-chevron {
  flex-shrink: 0;
  transition: transform 0.15s ease;
}
.wb-sub-chevron--open {
  transform: rotate(180deg);
}
.wb-workspace-menu {
  left: 0;
  right: auto;
  min-width: 180px;
  max-width: min(280px, 70vw);
}
.wb-actions {
  display: flex;
  align-items: center;
  gap: 2px;
  flex-shrink: 0;
}
.wb-sort {
  position: relative;
  display: inline-flex;
}
.wb-sort-menu {
  position: absolute;
  top: calc(100% + 4px);
  right: 0;
  z-index: 20;
  min-width: 168px;
  padding: 4px;
  border-radius: 8px;
  border: 1px solid;
  box-shadow: 0 6px 20px rgba(24, 33, 22, 0.12);
  display: flex;
  flex-direction: column;
  gap: 1px;
}
.wb-sort-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 6px 8px;
  border: none;
  background: none;
  border-radius: 5px;
  cursor: pointer;
  font-size: 12px;
  font-family: var(--lx-font-body);
  text-align: left;
  transition: background 0.15s;
}
.wb-sort-item:hover {
  background: rgba(24, 33, 22, 0.06);
}
.wb-sort-item--active {
  background: rgba(24, 33, 22, 0.09);
}
.wb-sort-label {
  flex: 1;
  min-width: 0;
  white-space: nowrap;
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
  margin-top: var(--lx-col-subrow-gap);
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
.wb-row-inner {
  display: flex;
  align-items: center;
  gap: 2px;
  min-width: 0;
  border-radius: 5px;
  transition: background 0.15s;
}
.wb-row-inner:hover {
  background: rgba(24, 33, 22, 0.05);
}
.wb-row-inner[draggable='true'] {
  cursor: grab;
}
.wb-row-inner[draggable='true']:active {
  cursor: grabbing;
}
.wb-row-btn,
.wb-row-file {
  display: flex;
  align-items: center;
  gap: 6px;
  height: 26px;
  flex: 1;
  min-width: 0;
  border-radius: 5px;
  padding: 0 6px;
  cursor: pointer;
  border: none;
  background: none;
  transition: background 0.15s;
  text-align: left;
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

.wb-ctx-menu {
  position: fixed;
  z-index: 3000;
  min-width: 140px;
  padding: 4px;
  border-radius: 8px;
  border: 1px solid;
  box-shadow: 0 6px 20px rgba(24, 33, 22, 0.12);
  display: flex;
  flex-direction: column;
  gap: 1px;
}
.wb-ctx-item {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  padding: 7px 10px;
  border: none;
  background: none;
  border-radius: 5px;
  cursor: pointer;
  font-size: 12px;
  font-family: var(--lx-font-body);
  text-align: left;
  transition: background 0.15s;
}
.wb-ctx-item:hover:not(:disabled) {
  background: rgba(24, 33, 22, 0.06);
}
.wb-ctx-item:disabled {
  cursor: not-allowed;
  opacity: 0.45;
}
.wb-ctx-item--danger {
  color: var(--lx-danger, #c24141);
}
.wb-ctx-item--danger:hover:not(:disabled) {
  background: rgba(194, 65, 65, 0.08);
}
</style>
