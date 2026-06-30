import { defineStore } from 'pinia'
import { ref, computed } from 'vue'

export type PanelType = 'browser' | 'viewer'

export interface ViewerFile {
  /** 相对工作空间根的路径（subPath）；也可能是绝对路径（由后端解析） */
  path: string
  /** 文件名 */
  name: string
  /** 工作空间根目录；缺省时由 FileViewerPanel 回退到会话/当前工作空间 */
  directory?: string
}

const WIDTH_LS_KEY = 'lx-right-workspace-width'
const RATIO_LS_KEY = 'lx-right-workspace-ratio'
const MIN_WIDTH = 280
const MAX_WIDTH = 640
const DEFAULT_WIDTH = 400
const MAX_PANELS = 2
const MIN_RATIO = 0.15
const MAX_RATIO = 0.85
const DEFAULT_RATIO = 0.5

function loadWidth(): number {
  try {
    const raw = localStorage.getItem(WIDTH_LS_KEY)
    const n = raw ? parseInt(raw, 10) : NaN
    if (!Number.isNaN(n) && n >= MIN_WIDTH && n <= MAX_WIDTH) return n
  } catch { /* ignore */ }
  return DEFAULT_WIDTH
}

function loadRatio(): number {
  try {
    const raw = localStorage.getItem(RATIO_LS_KEY)
    const n = raw ? parseFloat(raw) : NaN
    if (!Number.isNaN(n) && n >= MIN_RATIO && n <= MAX_RATIO) return n
  } catch { /* ignore */ }
  return DEFAULT_RATIO
}

/** 右侧工作空间双面板状态：浏览（文件树）+ 查看（file-viewer3），按选择先后上下 50/50 */
export const useRightWorkspaceStore = defineStore('rightWorkspace', () => {
  // 面板顺序（按首次打开先后），最多 2 个
  const order = ref<PanelType[]>([])
  const viewerFile = ref<ViewerFile | null>(null)
  const width = ref<number>(loadWidth())
  // 双面板时上方面板占比（0~1），用于拖拽调整上下高度
  const topRatio = ref<number>(loadRatio())
  // 工作空间浏览面板刷新计数：自增触发 WorkspaceBrowser 重新拉取文件树
  const browserRefreshTick = ref(0)

  const hasPanels = computed(() => order.value.length > 0)
  const hasBrowser = computed(() => order.value.includes('browser'))
  const hasViewer = computed(() => order.value.includes('viewer'))

  function pushPanel(type: PanelType) {
    if (order.value.includes(type)) return
    const next = [...order.value, type]
    // 超过上限时移除最早一个（保留最近两个）
    while (next.length > MAX_PANELS) next.shift()
    order.value = next
  }

  function openBrowser() {
    pushPanel('browser')
  }

  /** 触发工作空间浏览面板刷新（自增 tick，WorkspaceBrowser watch 后调用 refreshTree） */
  function refreshBrowser() {
    browserRefreshTick.value += 1
  }

  function openViewer(file: ViewerFile) {
    viewerFile.value = file
    pushPanel('viewer')
  }

  function closeBrowser() {
    order.value = order.value.filter((t) => t !== 'browser')
  }

  function closeViewer() {
    order.value = order.value.filter((t) => t !== 'viewer')
    viewerFile.value = null
  }

  function closeAll() {
    order.value = []
    viewerFile.value = null
  }

  function setWidth(w: number) {
    const clamped = Math.min(MAX_WIDTH, Math.max(MIN_WIDTH, Math.round(w)))
    width.value = clamped
    try {
      localStorage.setItem(WIDTH_LS_KEY, String(clamped))
    } catch { /* ignore */ }
  }

  function setTopRatio(r: number) {
    const clamped = Math.min(MAX_RATIO, Math.max(MIN_RATIO, r))
    topRatio.value = clamped
    try {
      localStorage.setItem(RATIO_LS_KEY, String(clamped))
    } catch { /* ignore */ }
  }

  return {
    order,
    viewerFile,
    width,
    topRatio,
    browserRefreshTick,
    hasPanels,
    hasBrowser,
    hasViewer,
    openBrowser,
    refreshBrowser,
    openViewer,
    closeBrowser,
    closeViewer,
    closeAll,
    setWidth,
    setTopRatio,
  }
})
