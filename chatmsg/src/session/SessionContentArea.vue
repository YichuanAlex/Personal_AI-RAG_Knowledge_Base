<script setup lang="ts">
import { computed } from "vue"
import { Button } from "../widget/button/Button"
import { Icon } from "../widget/icon/Icon"
import { SaveQueryProvider } from "../widget/context/SaveQuery"
import type { SessionContentAreaProps } from "./SessionContentArea.types"
import { SessionTitleBar } from "../titlebar/SessionTitleBar"
import { SessionTurnsRenderer } from "../sesturn/SessionTurnsRenderer"
import ConversationTurnRail from "../sesturn/ConversationTurnRail.vue"

const props = defineProps<SessionContentAreaProps>()

const isMainAppShell = computed(() => typeof window !== "undefined" && window.location.pathname.includes("/mainapp"))
const contentColumnCentered = computed(() => props.state.centered() && !isMainAppShell.value)
const showInContentTitleBar = computed(() => !props.hideTitleBar && props.deps.agentLayout?.showInContentTitleBar !== false && !isMainAppShell.value)
const hasInContentTitle = computed(() => showInContentTitleBar.value && !!(props.state.info()?.title || props.state.info()?.parentID))
const selectedAgentName = computed(() => props.deps.local.agent.current()?.name?.trim() ?? "")
const lastMessageAgentName = computed(() => {
  const agent = (props.state.lastUserMessage() as unknown as { agent?: string | { name?: string; id?: string } } | undefined)?.agent
  if (typeof agent === "string") return agent.trim()
  return agent?.name?.trim() || agent?.id?.trim() || ""
})
const effectiveBotName = computed(() => {
  const fromTurn = props.turnIdentity.botName?.trim()
  if (fromTurn) return fromTurn
  return selectedAgentName.value || lastMessageAgentName.value || ""
})

/** 与 SessionMainColumn 的 contentBg 语义一致；显式 none/transparent 用透明覆盖全局 CSS 的 #fff */
const contentAreaBgStyle = computed(() => {
  if (props.contentBg === undefined) return undefined
  const bg = props.contentBg
  if (!bg || bg === "none" || bg === "transparent") return { background: "transparent" }
  return { background: bg }
})

const dockPrompt = computed(() => Boolean(props.dockPrompt))
const dockPromptFlatTop = computed(() => Boolean(props.dockPromptFlatTop))

/** 仅未传 contentBg 时：非一体用白纸；一体 dock 时透明以继承 thread-paper 底色 */
const contentAreaPaperWhiteClass = computed(() => {
  if (props.contentBg !== undefined) return ""
  if (dockPrompt.value) return "bg-transparent"
  return "bg-white"
})

// /** 无背景色时不使用「纸张」阴影；未传 contentBg 时仍保留默认白底+阴影 */
// const contentAreaShadowClass = computed(() => {
//   if (props.contentBg === undefined) return "shadow-sm"
//   const bg = props.contentBg
//   if (!bg || bg === "none" || bg === "transparent") return ""
//   return "shadow-sm"
// })

const titleBarLanguage = computed(() => props.deps.language as unknown as { t: (key: string) => string })

/** 左侧缩略时间栏（暂隐藏，恢复时改为 true） */
const showTurnRail = false

function navigateBack() {
  const parentID = props.state.info()?.parentID
  if (!parentID) return
  props.deps.navigate(`/session/${parentID}`)
}

function onTitleKeyDownTitleBar(event: KeyboardEvent) {
  if (event.key === "Enter") {
    event.preventDefault()
    void props.handlers.saveTitleEditor()
    return
  }
  if (event.key === "Escape") {
    event.preventDefault()
    props.handlers.closeTitleEditor()
  }
}

function onCloseAutoFocusTitleBar(event: Event) {
  if (!props.state.title.pendingRename) return
  event.preventDefault()
  props.state.setTitle({ pendingRename: false })
  props.handlers.openTitleEditor()
}
</script>

<template>
  <template v-if="props.state.activeMessage()">
    <div class="relative w-full h-full min-w-0">
      <div
        class="absolute left-1/2 -translate-x-1/2 bottom-[calc(var(--prompt-height,8rem)+32px)] z-[60] pointer-events-none transition-all duration-200 ease-out"
        :class="
          props.state.autoScroll.userScrolled()
            ? 'opacity-100 translate-y-0 scale-100'
            : 'opacity-0 translate-y-2 scale-95 pointer-events-none'
        "
      >
        <button
          type="button"
          class="pointer-events-auto size-8 flex items-center justify-center rounded-full bg-background-base border border-border-base shadow-sm text-text-base hover:bg-background-stronger transition-colors"
          @click="props.handlers.resumeScroll"
        >
          <Icon.View name="arrow-down-to-line" />
        </button>
      </div>

      <div
        class="relative min-w-0 w-full h-full overflow-hidden overflow-x-hidden flex flex-col session-scroller"
        :style="{ '--session-title-height': hasInContentTitle ? '40px' : '0px' }"
        @wheel="(e) => props.deps.scrollGesture.handleWheel(e as never, props.handlers.markScrollGesture)"
        @touchstart="(e) => props.deps.scrollGesture.handleTouchStart(e as never)"
        @touchmove="(e) => props.deps.scrollGesture.handleTouchMove(e as never, props.handlers.markScrollGesture)"
        @touchend="() => props.deps.scrollGesture.handleTouchEnd()"
        @touchcancel="() => props.deps.scrollGesture.handleTouchEnd()"
        @pointerdown="
          (e) => {
            if (e.target !== e.currentTarget) return
            props.handlers.markScrollGesture(e.currentTarget)
          }
        "
        @scroll="
          (e) => {
            /* 滚动条拖拽无 wheel/外层 pointerdown，勿用 hasScrollGesture 跳过 handleScroll */
            props.state.autoScroll.handleScroll()
            props.handlers.markScrollGesture(e.currentTarget)
            props.handlers.scheduleScrollSpy(e.currentTarget as HTMLDivElement)
          }
        "
        @click="props.state.autoScroll.handleInteraction"
      >
        <SessionTitleBar.View
          v-if="showInContentTitleBar"
          :sessionID="props.state.persistedSessionId()"
          :parentID="props.state.info()?.parentID"
          :title="props.state.info()?.title"
          :editing="props.state.title.editing"
          :draft="props.state.title.draft"
          :saving="props.state.title.saving"
          :menuOpen="props.state.title.menuOpen"
          :pendingRename="props.state.title.pendingRename"
          :centered="contentColumnCentered"
          :language="titleBarLanguage"
          :onNavigateBack="navigateBack"
          :onTitleDblClick="props.handlers.openTitleEditor"
          :onTitleInput="(value) => props.state.setTitle({ draft: value })"
          :onTitleKeyDown="onTitleKeyDownTitleBar"
          :onTitleBlur="() => props.handlers.closeTitleEditor()"
          :setTitleRef="(el) => props.handlers.setTitleRef(el as HTMLInputElement | undefined)"
          :onMenuOpenChange="(open) => props.state.setTitle({ menuOpen: open })"
          :onCloseAutoFocus="onCloseAutoFocusTitleBar"
          :onRename="() => props.state.setTitle({ pendingRename: true, menuOpen: false })"
          :onArchive="(id) => void props.handlers.archiveSession(id)"
          :onDelete="async (sid) => { await props.handlers.deleteSession(sid) }"
          :onInjectPrompt="props.onInjectPrompt"
          :onShareSession="props.onShareSession"
          :dialogShow="props.deps.dialog.show"
        />

        <div
          class="flex-1 min-h-0 overflow-hidden flex flex-col shrink-0"
          :class="[
            dockPrompt
              ? 'w-full min-w-0'
              : contentColumnCentered
                ? 'md:min-w-[880px] md:max-w-[880px] md:mx-auto 3xl:min-w-[1280px] 3xl:max-w-[1280px] 4xl:min-w-[1680px] 4xl:max-w-[1680px] 5xl:min-w-[1980px] 5xl:max-w-[1980px]'
                : '',
            isMainAppShell || dockPrompt ? 'px-0' : 'px-4 md:px-6',
            hasInContentTitle ? 'mt-2' : contentColumnCentered && !dockPrompt ? 'mt-0.5' : 'mt-0',
          ]"
        >
          <div
            data-component="session-content-body"
            class="flex min-h-0 min-w-0 flex-1 items-stretch"
          >
          <ConversationTurnRail
            v-if="showTurnRail"
            :messages="props.state.renderedUserMessages()"
            :active-message-i-d="props.state.activeMessage()?.id"
            @select="(id) => props.handlers.scrollToMessage({ id })"
          />
          <div
            :ref="(el) => props.handlers.setScrollRef(el as HTMLDivElement | undefined)"
            data-scrollable
            data-session-content-area
            :data-in-thread-paper="dockPrompt ? 'true' : undefined"
            :data-mainapp-shell="isMainAppShell ? 'true' : 'false'"
            role="log"
            :style="contentAreaBgStyle"
            class="flex-1 min-h-0 overflow-y-auto overflow-x-hidden flex flex-col gap-12 items-start justify-start transition-[margin] border-0 w-full min-w-full"
            :class="[
              dockPrompt
                ? dockPromptFlatTop
                  ? 'pb-4 md:pb-6 rounded-none'
                  /* 仅左上圆角：右上保持直角，滚动条与纸张右缘同一竖线，避免 inner 圆角让轨道看起来「离右缘有空隙」 */
                  : 'pb-4 md:pb-6 rounded-tl-xl rounded-b-none'
                : 'pb-8 md:pb-14 rounded-xl',
              contentAreaPaperWhiteClass,
              isMainAppShell ? 'pt-0 pl-5 pr-0 mb-0' : 'pt-2 pl-0 pr-0 mb-0',
            ]"
            @scroll="
              (e) => {
                /* 与外层一致：滚动条拖拽等场景也必须跑 handleScroll，否则贴底时 userScrolled 不会清零 */
                props.state.autoScroll.handleScroll()
                props.handlers.markScrollGesture(e.currentTarget)
                props.handlers.scheduleScrollSpy(e.currentTarget as HTMLDivElement)
              }
            "
          >
            <SaveQueryProvider :value="{ onSaveAsQuery: props.onExtractSql ?? (() => {}) }">
              <div :ref="(el) => props.state.autoScroll.contentRef(el as HTMLDivElement | undefined)" class="flex flex-col gap-12 items-start justify-start w-full">
                  <div v-if="props.state.store.turnStart > 0" class="w-full flex justify-center">
                    <Button.View variant="ghost" size="large" class="text-12-medium opacity-50" @click="props.state.setStore('turnStart', 0)">
                      {{ props.deps.language.t("session.messages.renderEarlier") }}
                    </Button.View>
                  </div>
                  <div v-if="props.state.historyMore()" class="w-full flex justify-center">
                    <Button.View
                      variant="ghost"
                      size="large"
                      class="text-12-medium opacity-50"
                      :disabled="props.state.historyLoading()"
                      @click="
                        () => {
                          const id = props.state.persistedSessionId()
                          if (!id) return
                          props.state.setStore('turnStart', 0)
                          props.deps.sync.session.history.loadMore(id)
                        }
                      "
                    >
                      {{
                        props.state.historyLoading()
                          ? props.deps.language.t("session.messages.loadingEarlier")
                          : props.deps.language.t("session.messages.loadEarlier")
                      }}
                    </Button.View>
                  </div>
                  <SessionTurnsRenderer.View
                    :sessionID="props.state.persistedSessionId()!"
                    :messages="props.state.renderedUserMessages()"
                    :lastUserMessageID="props.state.lastUserMessage()?.id"
                    :variant="'chat'"
                    :botName="effectiveBotName"
                    :botAvatar="props.turnIdentity.botAvatar"
                    :userAvatar="props.turnIdentity.userAvatar"
                    :userName="props.turnIdentity.userName"
                    :showTurnActions="props.showTurnActions"
                    :showDiffs="props.showDiffs"
                    :reasoningDisplay="props.reasoningDisplay"
                    :turnClasses="{
                      root: 'min-w-0 w-full relative',
                      content: 'flex flex-col justify-between !overflow-visible',
                      container: isMainAppShell
                        ? 'w-full px-0'
                        : dockPrompt
                          ? 'w-full px-3 md:px-4'
                          : 'w-full px-4 md:px-6',
                    }"
                    :anchorFn="props.handlers.anchor"
                    :showTurnRail="false"
                    :wrapperClassList="(_messageID: string) => ({
                      'min-w-0 w-full max-w-full': !contentColumnCentered,
                      'min-w-full w-full max-w-full': contentColumnCentered,
                      'md:max-w-[880px] 3xl:max-w-[1280px] 4xl:max-w-[1680px] 5xl:max-w-[1980px]':
                        contentColumnCentered && !dockPrompt,
                    })"
                    :onExportDocx="props.onExportDocx"
                    :onExportPdf="props.onExportPdf"
                    :onShare="props.onShare"
                    :onSaveLocal="props.onSaveLocal"
                    :onExtractSql="props.onExtractSql"
                  />
              </div>
            </SaveQueryProvider>
          </div>
          </div>
        </div>
      </div>
    </div>
  </template>
  <div v-else class="flex items-center justify-center h-full text-text-weaker text-14-regular">
    开始对话吧
  </div>
</template>
