<script setup lang="ts">
import { computed } from "vue"
import { PromptArea } from "./PromptArea"
import type { PermissionRequest } from "./PromptArea.types"
import { resolveQueryFileContent } from "./resolveQueryFileContent"
import type { SessionPromptAreaProps } from "./SessionPromptArea.types"

const props = defineProps<SessionPromptAreaProps>()

const isMainAppShell = computed(() => typeof window !== "undefined" && window.location.pathname.includes("/mainapp"))
const promptCentered = computed(() => props.centered && !isMainAppShell.value)

const dockOuterClass = computed(() => {
  const main = isMainAppShell.value
  if (props.persistedSessionId) {
    const justify = main ? "justify-end" : "justify-center"
    const pad = main ? "px-0" : "px-4 md:px-0"
    const topPad = main ? "pt-0" : "pt-8"
    return `absolute inset-x-0 bottom-0 ${topPad} pb-0 md:pb-0 flex flex-col ${justify} items-center z-50 ${pad} bg-gradient-to-t from-background-base via-background-base to-transparent pointer-events-none`
  }
  if (main) {
    return "absolute inset-0 flex flex-col justify-end items-center z-50 px-0 pb-2 md:pb-3 pt-8 pointer-events-none bg-gradient-to-t from-background-base via-background-base to-transparent"
  }
  return "absolute inset-0 flex flex-col justify-center items-center z-50 px-4 md:px-0 pointer-events-none"
})

const queryListProvider = undefined

function getPermissionRequest(): PermissionRequest | undefined {
  const r = props.state.request()
  if (!r || typeof (r as { permission?: string }).permission !== "string") return undefined
  const p = r as unknown as { permission: string; patterns?: string[] }
  return { permission: p.permission, patterns: p.patterns ?? [] }
}

const promptLanguage = computed(() => props.deps.language as unknown as { t: (key: string) => string })
</script>

<template>
  <div :ref="(el) => props.handlers.setPromptDockRef(el as HTMLDivElement | undefined)" :class="dockOuterClass">
    <div v-if="abovePrompt" class="w-full pointer-events-auto shrink-0">
      <component :is="abovePrompt" />
    </div>
    <template v-if="!persistedSessionId && deps.agentLayout?.NewSessionWelcome">
      <div
        :class="
          !isMainAppShell
            ? 'flex w-full flex-1 flex-col items-center justify-center'
            : 'flex w-full flex-1 flex-col items-center justify-end min-h-0 pb-2'
        "
      >
        <div v-if="!isMainAppShell" class="flex-1 min-h-0" />
        <div
          :class="
            !isMainAppShell
              ? 'flex w-full shrink-0 flex-col items-center translate-y-[-3rem]'
              : 'flex w-full shrink-0 flex-col items-center'
          "
        >
          <component :is="deps.agentLayout!.NewSessionWelcome" />
          <PromptArea.View
            :centered="promptCentered"
            :request="getPermissionRequest()"
            :responding="state.ui.responding"
            :on-decide="handlers.decide"
            :prompt-ready="deps.prompt.ready()"
            :prompt-fallback="deps.handoff.session.get(state.sessionKey())?.prompt || deps.language.t('prompt.loading')"
            :input-ref="(el) => handlers.setInputRef(el as HTMLDivElement)"
            :new-session-worktree="state.newSessionWorktree()"
            :on-new-session-worktree-reset="() => state.setStore('newSessionWorktree', 'main')"
            :on-submit="handlers.resumeScroll"
            :model-selector-hide-search-bar="deps.agentLayout?.modelSelectorHideSearchBar"
            :language="promptLanguage"
            :resolve-query-file-content="resolveQueryFileContent"
            :query-list-provider="queryListProvider"
            :flush-horizontal="isMainAppShell"
          />
        </div>
        <div v-if="!isMainAppShell" class="flex-1 min-h-0" />
      </div>
    </template>
    <PromptArea.View
      v-else
      :centered="promptCentered"
      :request="getPermissionRequest()"
      :responding="state.ui.responding"
      :on-decide="handlers.decide"
      :prompt-ready="deps.prompt.ready()"
      :prompt-fallback="deps.handoff.session.get(state.sessionKey())?.prompt || deps.language.t('prompt.loading')"
      :input-ref="(el) => handlers.setInputRef(el as HTMLDivElement)"
      :new-session-worktree="state.newSessionWorktree()"
      :on-new-session-worktree-reset="() => state.setStore('newSessionWorktree', 'main')"
      :on-submit="handlers.resumeScroll"
      :model-selector-hide-search-bar="deps.agentLayout?.modelSelectorHideSearchBar"
      :language="promptLanguage"
      :resolve-query-file-content="resolveQueryFileContent"
      :query-list-provider="queryListProvider"
      :flush-horizontal="isMainAppShell"
    />
  </div>
</template>
