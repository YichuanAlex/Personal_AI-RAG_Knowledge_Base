<script setup lang="ts">
import { computed } from "vue"
import { ProgressCircle } from "../widget/progress-circle/ProgressCircle"
import { Button } from "../widget/button/Button"
import { SessionExplorerUiBridge } from "../session/SessionExplorerUiBridge"
import { SyncContext } from "../session/SyncContext"
import { useLanguage } from "../runtime/i18n/LanguageContext"
import { AgentSessionLayout } from "../titlebar/AgentSessionLayout"
import { useSessionRouteParams } from "../session/SessionRouteParams"
import type { AssistantMessage } from "../shared/sdk/client"
import { ArrayUtil } from "../shared/agutils/ArrayUtil"

const props = withDefaults(defineProps<{ variant?: "button" | "indicator" }>(), { variant: "button" })

const bridge = SessionExplorerUiBridge.useOptional()
const sync = SyncContext.use()
const language = useLanguage()
const agentLayout = AgentSessionLayout.use()
const params = useSessionRouteParams()

const contextPanelEnabled = computed(() => agentLayout?.contextPanelEnabled?.() ?? true)
const sessionKey = computed(() => `${params.dir ?? ""}${params.id ? "/" + params.id : ""}`)
const tabs = computed(() => {
  if (!bridge) return { open: () => {}, setActive: () => {} }
  const layout = bridge.layout as {
    tabs: (key: string) => { open: (v: string) => void; setActive: (v: string) => void }
  }
  return layout.tabs(sessionKey.value)
})
const messages = computed(() => (params.id ? (sync.data.message[params.id] ?? []) : []))

const usd = computed(
  () =>
    new Intl.NumberFormat(language.locale(), {
      style: "currency",
      currency: "USD",
    }),
)

const cost = computed(() => {
  const total = messages.value.reduce((sum, x) => sum + (x.role === "assistant" ? (x.cost ?? 0) : 0), 0)
  return usd.value.format(total)
})

const context = computed(() => {
  const locale = language.locale()
  const last = ArrayUtil.findLast(messages.value, (x) => {
    if (x.role !== "assistant") return false
    if (!x.tokens) return false
    const total =
      (x.tokens.input ?? 0) +
      (x.tokens.output ?? 0) +
      (x.tokens.reasoning ?? 0) +
      (x.tokens.cache?.read ?? 0) +
      (x.tokens.cache?.write ?? 0)
    return total > 0
  }) as AssistantMessage | undefined
  if (!last || !last.tokens) return undefined
  const total =
    (last.tokens.input ?? 0) +
    (last.tokens.output ?? 0) +
    (last.tokens.reasoning ?? 0) +
    (last.tokens.cache?.read ?? 0) +
    (last.tokens.cache?.write ?? 0)
  const model = sync.data.provider.all.find((x) => x.id === last.providerID)?.models[last.modelID]
  return {
    tokens: total.toLocaleString(locale),
    percentage: model?.limit?.context ? Math.round((total / model.limit.context) * 100) : null,
  }
})

const tooltipTitle = computed(() => {
  const ctx = context.value
  const parts = [
    ctx ? `${language.t("context.usage.tokens")}: ${ctx.tokens}` : "",
    ctx ? `${language.t("context.usage.usage")}: ${ctx.percentage ?? 0}%` : "",
    `${language.t("context.usage.cost")}: ${cost.value}`,
  ].filter(Boolean)
  return parts.join(" · ")
})

function openContext() {
  if (!params.id || !bridge) return
  const layout = bridge.layout as {
    tabs: (key: string) => { open: (v: string) => void; setActive: (v: string) => void }
    fileTree: { open: () => void; setTab: (v: string) => void }
  }
  layout.fileTree.open()
  layout.fileTree.setTab("all")
  tabs.value.open("context")
  tabs.value.setActive("context")
}
</script>

<template>
  <div v-if="params.id && contextPanelEnabled && bridge">
    <template v-if="props.variant === 'indicator'">
      <div class="flex items-center justify-center" :title="tooltipTitle">
        <ProgressCircle.View :size="16" :stroke-width="2" :percentage="context?.percentage ?? 0" />
      </div>
    </template>
    <Button.View
      v-else
      type="button"
      variant="ghost"
      class="size-6"
      :title="tooltipTitle"
      :aria-label="language.t('context.usage.view')"
      @click="openContext"
    >
      <div class="flex items-center justify-center">
        <ProgressCircle.View :size="16" :stroke-width="2" :percentage="context?.percentage ?? 0" />
      </div>
    </Button.View>
  </div>
</template>
