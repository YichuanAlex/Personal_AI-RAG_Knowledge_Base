import { ref, computed, onMounted, onBeforeUnmount, unref, type ComputedRef, type Ref } from "vue"
import type { AgentOption, ProviderOption } from "../sespage/SessionMainColumn.types"
import {
  sessionAgentDropdownLabel,
  sortSessionDropdownAgents,
} from "./sortSessionDropdownAgents"
import {
  bindPromptFooterDropdown,
  closeExclusivePromptFooterDropdown,
  openExclusivePromptFooterDropdown,
} from "../prompt/promptFooterDropdownCoordinator"

/** useAgentModelSelector 的参数 */
export interface UseAgentModelSelectorOptions {
  /** 可选智能体列表（原始数据，composable 内部会过滤 hidden 和 subagent） */
  agents: ComputedRef<AgentOption[]> | Ref<AgentOption[]>
  /** 含 hidden / coordinator，仅用于解析选中项展示名 */
  agentLabelCatalog?: ComputedRef<AgentOption[]> | Ref<AgentOption[]>
  /** 可选模型提供商列表 */
  providers: ComputedRef<ProviderOption[]> | Ref<ProviderOption[]>
  /** 当前选中的智能体名称 */
  selectedAgentName: ComputedRef<string | undefined> | Ref<string | undefined>
  /** 当前选中的模型提供商 ID */
  selectedProviderId: ComputedRef<string | undefined> | Ref<string | undefined>
  /** 当前选中的模型 ID */
  selectedModelId: ComputedRef<string | undefined> | Ref<string | undefined>
  /** 智能体选择回调 */
  onSelectAgent: (name: string) => void
  /** 模型选择回调 */
  onSelectModel: (providerId: string, modelId: string) => void
  /** 下拉菜单的 CSS 类名（全局点击关闭时排除） */
  dropdownMenuClass?: string
  /** 触发器按钮的 CSS 类名（全局点击关闭时排除） */
  triggerBtnClass?: string
}

export function useAgentModelSelector(options: UseAgentModelSelectorOptions) {
  const agentTriggerRef = ref<HTMLElement | null>(null)
  const modelTriggerRef = ref<HTMLElement | null>(null)
  const agentDropdownOpen = ref(false)
  const modelDropdownOpen = ref(false)
  const agentDropdownStyle = ref<Record<string, string>>({})
  const modelDropdownStyle = ref<Record<string, string>>({})

  // 过滤后的智能体列表（排除 hidden、subagent、群组专用 coordinator）
  const dropdownAgents = computed(() => {
    const agents = unref(options.agents) ?? []
    const filtered = agents.filter(
      (a) =>
        Boolean(a?.name) &&
        !a.hidden &&
        a.mode !== "subagent" &&
        a.mode !== "coordinator",
    )
    return sortSessionDropdownAgents(filtered)
  })

  const dropdownProviders = computed(() => unref(options.providers) ?? [])

  /** catalog 未就绪时保留上一帧友好名称，避免 raw id ↔ display_name 来回跳 */
  const agentLabelByName = new Map<string, string>()
  const modelLabelByKey = new Map<string, string>()

  const agentDisplay = computed(() => {
    const name = unref(options.selectedAgentName)
    const labelPool = [
      ...(unref(options.agentLabelCatalog) ?? []),
      ...dropdownAgents.value,
    ]
    const seen = new Set<string>()
    const current = labelPool.find((a) => {
      if (!a?.name || a.name !== name || seen.has(a.name)) return false
      seen.add(a.name)
      return true
    })
    if (current && name) {
      const label = sessionAgentDropdownLabel(current)
      agentLabelByName.set(name, label)
      return label
    }
    const cached = name ? agentLabelByName.get(name) : undefined
    if (cached && name) return cached
    return name ?? "默认"
  })

  const modelDisplay = computed(() => {
    const providerId = unref(options.selectedProviderId)
    const modelId = unref(options.selectedModelId)
    const key = `${providerId ?? ""}:${modelId ?? ""}`
    for (const p of dropdownProviders.value) {
      if (!p.models) continue
      for (const [mk, m] of Object.entries(p.models)) {
        if (mk === modelId && p.id === providerId) {
          const label = m.name ?? m.id ?? mk
          if (key) modelLabelByKey.set(key, label)
          return label
        }
      }
    }
    const cached = modelLabelByKey.get(key)
    if (cached) return cached
    return modelId ?? "默认模型"
  })

  // 下拉框定位计算
  function calcDropdownStyle(trigger: HTMLElement | null): Record<string, string> {
    if (!trigger) return { visibility: "hidden" }
    const rect = trigger.getBoundingClientRect()
    return {
      position: "fixed",
      bottom: `${globalThis.innerHeight - rect.top + 6}px`,
      left: `${Math.max(0, rect.left)}px`,
      minWidth: `${Math.max(rect.width, 200)}px`,
    }
  }

  function toggleAgent() {
    if (agentDropdownOpen.value) {
      closeAgentDropdown()
      return
    }
    openExclusivePromptFooterDropdown("agent")
    modelDropdownOpen.value = false
    agentDropdownOpen.value = true
    agentDropdownStyle.value = calcDropdownStyle(agentTriggerRef.value)
  }

  function toggleModel() {
    if (modelDropdownOpen.value) {
      closeModelDropdown()
      return
    }
    openExclusivePromptFooterDropdown("model")
    agentDropdownOpen.value = false
    modelDropdownOpen.value = true
    modelDropdownStyle.value = calcDropdownStyle(modelTriggerRef.value)
  }

  function closeAgentDropdown() {
    closeExclusivePromptFooterDropdown("agent", (open) => {
      agentDropdownOpen.value = open
    })
  }

  function closeModelDropdown() {
    closeExclusivePromptFooterDropdown("model", (open) => {
      modelDropdownOpen.value = open
    })
  }

  function selectAgent(name: string) {
    options.onSelectAgent(name)
    closeAgentDropdown()
  }

  function selectModel(providerId: string, modelId: string) {
    options.onSelectModel(providerId, modelId)
    closeModelDropdown()
  }

  function closeAll() {
    closeAgentDropdown()
    closeModelDropdown()
  }

  // 全局点击关闭下拉
  function onDocumentClick(e: MouseEvent) {
    const target = e.target as HTMLElement | null
    if (!target) return
    if (options.dropdownMenuClass && target.closest(`.${options.dropdownMenuClass}`)) return
    if (options.triggerBtnClass && target.closest(`.${options.triggerBtnClass}`)) return
    closeAll()
  }

  let unbindAgentCoordinator: (() => void) | undefined
  let unbindModelCoordinator: (() => void) | undefined

  onMounted(() => {
    document.addEventListener("click", onDocumentClick)
    unbindAgentCoordinator = bindPromptFooterDropdown("agent", (open) => {
      agentDropdownOpen.value = open
    })
    unbindModelCoordinator = bindPromptFooterDropdown("model", (open) => {
      modelDropdownOpen.value = open
    })
  })
  onBeforeUnmount(() => {
    document.removeEventListener("click", onDocumentClick)
    unbindAgentCoordinator?.()
    unbindModelCoordinator?.()
  })

  return {
    setAgentTriggerRef: (el: unknown) => {
      agentTriggerRef.value = el instanceof HTMLElement ? el : null
    },
    setModelTriggerRef: (el: unknown) => {
      modelTriggerRef.value = el instanceof HTMLElement ? el : null
    },
    agentDropdownOpen,
    modelDropdownOpen,
    agentDropdownStyle,
    modelDropdownStyle,
    dropdownAgents,
    dropdownProviders,
    agentDisplay,
    modelDisplay,
    toggleAgent,
    toggleModel,
    selectAgent,
    selectModel,
    closeAll,
  }
}
