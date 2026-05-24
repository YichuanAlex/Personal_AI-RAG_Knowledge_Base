/** 加载动画最少显示时长（毫秒） */
const SPINNER_MIN_DURATION_MS = 400

const DOT_TRANSITION = "transform 0.12s ease-in-out"
const DOT_BASE =
  "display: inline-block; width: 8px; height: 8px; border-radius: 50%; background: var(--text-interactive-base, #6366f1); transform-origin: center; transition: " +
  DOT_TRANSITION

function createSpinnerElement(): HTMLElement {
  const spinner = document.createElement("div")
  spinner.setAttribute("data-chart-loading", "true")
  spinner.setAttribute("data-chart-loading-since", String(Date.now()))
  spinner.style.cssText = `
    display: flex;
    align-items: center;
    justify-content: center;
    min-height: 400px;
    color: var(--text-base, #666);
    font-size: 14px;
  `
  spinner.innerHTML = `
    <div style="display: flex; flex-direction: column; align-items: center; gap: 12px;">
      <div style="display: flex; align-items: center; gap: 6px;" data-chart-dots>
        <span style="${DOT_BASE};" data-chart-dot data-dot-index="0"></span>
        <span style="${DOT_BASE};" data-chart-dot data-dot-index="1"></span>
        <span style="${DOT_BASE};" data-chart-dot data-dot-index="2"></span>
      </div>
      <div>正在加载图表数据...</div>
    </div>
  `
  const dots = spinner.querySelectorAll<HTMLElement>("[data-chart-dot]")
  let phase = 0
  const tick = () => {
    dots.forEach((el, i) => {
      el.style.transform = i === phase ? "scale(1.25)" : "scale(0.5)"
      el.style.opacity = i === phase ? "1" : "0.6"
    })
    phase = (phase + 1) % 3
  }
  tick()
  const id = setInterval(() => {
    if (!spinner.isConnected) {
      clearInterval(id)
      return
    }
    tick()
  }, 120)
  return spinner
}

/** 确保容器内显示 loading：仅当容器内无 spinner 时创建并添加，依赖 morphdom 保护避免被移除 */
function ensureLoadingSpinnerImpl(container: HTMLElement): void {
  if (container.querySelector('[data-chart-loading="true"]')) return
  container.appendChild(createSpinnerElement())
}

/** 从容器移除 loading 节点 */
function releaseLoadingSpinnerImpl(container: HTMLElement): void {
  const spinner = container.querySelector<HTMLElement>('[data-chart-loading="true"]')
  if (spinner && spinner.parentElement) spinner.remove()
}

async function waitSpinnerMinDurationImpl(container: HTMLElement): Promise<void> {
  const spinner = container.querySelector('[data-chart-loading="true"]')
  if (!spinner) return
  const since = spinner.getAttribute("data-chart-loading-since")
  if (!since) return
  const elapsed = Date.now() - Number(since)
  const wait = SPINNER_MIN_DURATION_MS - elapsed
  if (wait > 0) await new Promise((r) => setTimeout(r, wait))
}

function createLoadingSpinnerImpl(): HTMLElement {
  return createSpinnerElement()
}

function createChartErrorImpl(message: string): HTMLElement {
  const errorDiv = document.createElement("div")
  errorDiv.setAttribute("data-chart-error", "true")
  errorDiv.style.cssText = `
    display: flex;
    align-items: center;
    justify-content: center;
    min-height: 200px;
    color: var(--text-base, #666);
    font-size: 14px;
    padding: 1rem;
  `
  errorDiv.innerHTML = `
    <div style="display: flex; flex-direction: column; align-items: center; gap: 12px; text-align: center;">
      <div style="
        width: 48px;
        height: 48px;
        border-radius: 50%;
        background: var(--surface-weak, rgba(0,0,0,0.05));
        display: flex;
        align-items: center;
        justify-content: center;
        color: var(--text-weak, #999);
        font-size: 24px;
      ">⚠️</div>
      <div style="color: var(--text-base, #666);">
        <div style="font-weight: 500; margin-bottom: 4px;">图表渲染失败</div>
        <div style="font-size: 12px; color: var(--text-weak, #999);">${message}</div>
      </div>
    </div>
  `
  return errorDiv
}

/**
 * 图表 DOM 辅助门面
 *
 * 负责统一管理图表容器中的 loading 与错误节点。
 *
 * 核心功能：
 * - 管理 loading spinner 生命周期
 * - 保证最小 loading 展示时长
 * - 构建图表错误占位节点
 */
export class ChartDom {
  /** 加载动画最少显示时长（毫秒），供外部诊断或对齐策略使用 */
  static readonly SPINNER_MIN_DURATION_MS = SPINNER_MIN_DURATION_MS

  /**
   * 确保容器内存在 loading 动画
   *
   * @param container - 图表容器
   */
  static ensureLoadingSpinner(container: HTMLElement): void {
    ensureLoadingSpinnerImpl(container)
  }

  /**
   * 释放容器内 loading 动画
   *
   * @param container - 图表容器
   */
  static releaseLoadingSpinner(container: HTMLElement): void {
    releaseLoadingSpinnerImpl(container)
  }

  /**
   * 等待 spinner 最小展示时长
   *
   * @param container - 图表容器
   * @returns 等待任务 Promise
   */
  static waitSpinnerMinDuration(container: HTMLElement): Promise<void> {
    return waitSpinnerMinDurationImpl(container)
  }

  /**
   * 创建 loading 节点
   *
   * @returns loading DOM 节点
   */
  static createLoadingSpinner(): HTMLElement {
    return createLoadingSpinnerImpl()
  }

  /**
   * 创建图表错误节点
   *
   * @param message - 错误信息
   * @returns 错误 DOM 节点
   */
  static createChartError(message: string): HTMLElement {
    // 统一通过门面构建错误节点，保持样式与语义一致
    return createChartErrorImpl(message)
  }
}
