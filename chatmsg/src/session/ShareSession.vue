<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from "vue"
import { Dialog, useDialog } from "../widget/dialog/Dialog"
import { ToastArk } from "../widget/toast/ToastArk"
import Icon from "../widget/icon/Icon.vue"
import { createSessionShare } from "./ShareSessionApi"
import "./share-session.css"

const props = defineProps<{
  url?: string
  shareCode?: string
  allowContinueAsk?: boolean
  sessionId?: string
  userMessageId?: string
  userId?: string
  containerStyle?: Record<string, string>
}>()

const dialogApi = useDialog()
const loading = ref(false)
const errorMessage = ref<string | null>(null)
const allowContinueAsk = ref(props.allowContinueAsk ?? false)
const result = ref<{ url: string; shareCode: string } | null>(
  props.url ? { url: props.url, shareCode: props.shareCode ?? "" } : null,
)

const generated = computed(() => !!result.value)
const copiedKey = ref<string | null>(null)
let copiedTimer: ReturnType<typeof setTimeout> | undefined

const scopeLabel = computed(() => (props.userMessageId ? "当前回复" : "整个会话"))

const dialogDescription = computed(() =>
  props.userMessageId
    ? "生成分享码或链接，供他人查看本条助手回复。"
    : "生成分享码或链接，供他人查看此会话。",
)

function friendlyError(message: string): string {
  const raw = message.startsWith("Share creation failed: ")
    ? message.slice("Share creation failed: ".length)
    : message
  if (raw.includes("shareMapper") || raw.includes("MapperHolder")) {
    return "分享存储未就绪，请重启后端服务后重试。"
  }
  return raw
}

function selectInputText(event: FocusEvent) {
  const el = event.target as HTMLInputElement | null
  el?.select()
}

function handleCopy(text: string, key: string) {
  if (!text) return
  navigator.clipboard.writeText(text).then(
    () => {
      copiedKey.value = key
      clearTimeout(copiedTimer)
      copiedTimer = setTimeout(() => {
        copiedKey.value = null
      }, 2000)
    },
    () => ToastArk.showToast({ title: "复制失败", variant: "error" }),
  )
}

async function handleGenerate() {
  if (!props.sessionId || loading.value) return
  loading.value = true
  errorMessage.value = null
  try {
    const data = await createSessionShare({
      sessionId: props.sessionId,
      userId: props.userId,
      userMessageId: props.userMessageId,
      allowContinueAsk: allowContinueAsk.value,
    })
    result.value = {
      url: data.url,
      shareCode: data.shareCode,
    }
  } catch (e) {
    const msg = friendlyError(e instanceof Error ? e.message : String(e))
    errorMessage.value = msg
    ToastArk.showToast({ title: "生成分享失败", description: msg, variant: "error" })
  } finally {
    loading.value = false
  }
}

function handleCopyAll() {
  if (!result.value) return
  handleCopy(`分享码：${result.value.shareCode}\n分享链接：${result.value.url}`, "all")
}

function onEscapeKey(e: KeyboardEvent) {
  if (e.key === "Escape") dialogApi.close()
}

onMounted(() => {
  document.addEventListener("keydown", onEscapeKey)
  if (!result.value && props.sessionId) {
    void handleGenerate()
  }
})

onUnmounted(() => {
  document.removeEventListener("keydown", onEscapeKey)
})
</script>

<template>
  <Dialog.View
    title="分享对话"
    :description="dialogDescription"
    fit
    no-scroll
    :container-style="containerStyle ?? {}"
  >
    <div data-component="share-session">
      <div class="share-session__meta">
        <span class="share-session__scope">{{ scopeLabel }}</span>
        <span v-if="loading" class="share-session__status" data-tone="loading">
          <span class="share-session__spinner" aria-hidden="true" />
          生成中
        </span>
        <span v-else-if="generated" class="share-session__status" data-tone="ok">
          <Icon name="circle-check" size="small" />
          已就绪
        </span>
      </div>

      <div v-if="errorMessage && !generated" class="share-session__banner" data-tone="error">
        <Icon name="circle-x" size="small" />
        <span class="share-session__banner-text" :title="errorMessage">{{ errorMessage }}</span>
        <button type="button" class="share-session__banner-action" @click="handleGenerate">重试</button>
      </div>

      <label class="share-session__option">
        <input v-model="allowContinueAsk" type="checkbox" :disabled="loading || generated" />
        <span class="share-session__option-copy">
          <span class="share-session__option-title">允许继续提问</span>
          <span class="share-session__option-desc">对方打开分享后可继续向助手提问</span>
        </span>
      </label>

      <div class="share-session__panel">
        <div class="share-session__field">
          <label class="share-session__field-label">分享码</label>
          <div class="share-session__field-row">
            <input
              type="text"
              readonly
              class="share-session__input"
              :value="result?.shareCode ?? ''"
              :placeholder="loading ? '生成中…' : '—'"
              :disabled="!generated"
              aria-label="分享码"
              @focus="selectInputText"
            />
            <button
              type="button"
              class="share-session__icon-btn"
              :data-copied="copiedKey === 'code' ? '' : undefined"
              :disabled="!generated"
              :aria-label="copiedKey === 'code' ? '已复制分享码' : '复制分享码'"
              @click="result && handleCopy(result.shareCode, 'code')"
            >
              <Icon :name="copiedKey === 'code' ? 'check' : 'copy'" size="small" />
            </button>
          </div>
        </div>

        <div class="share-session__divider" aria-hidden="true" />

        <div class="share-session__field">
          <label class="share-session__field-label">分享链接</label>
          <div class="share-session__field-row">
            <input
              type="text"
              readonly
              class="share-session__input share-session__input--url"
              :value="result?.url ?? ''"
              :placeholder="loading ? '生成中…' : '—'"
              :disabled="!generated"
              aria-label="分享链接"
              @focus="selectInputText"
            />
            <button
              type="button"
              class="share-session__icon-btn"
              :data-copied="copiedKey === 'url' ? '' : undefined"
              :disabled="!generated"
              :aria-label="copiedKey === 'url' ? '已复制链接' : '复制链接'"
              @click="result && handleCopy(result.url, 'url')"
            >
              <Icon :name="copiedKey === 'url' ? 'check' : 'copy'" size="small" />
            </button>
          </div>
        </div>
      </div>
    </div>

    <template #footer>
      <div class="share-session__footer">
        <button type="button" class="share-session__btn share-session__btn--ghost" @click="dialogApi.close()">
          关闭
        </button>
        <button
          v-if="generated"
          type="button"
          class="share-session__btn share-session__btn--ghost"
          :disabled="loading"
          @click="handleCopyAll"
        >
          <Icon :name="copiedKey === 'all' ? 'check' : 'copy'" size="small" />
          {{ copiedKey === "all" ? "已复制" : "复制全部" }}
        </button>
        <button
          v-if="!generated && !loading"
          type="button"
          class="share-session__btn share-session__btn--primary"
          :disabled="!sessionId"
          @click="handleGenerate"
        >
          生成分享
        </button>
        <button
          v-else-if="generated"
          type="button"
          class="share-session__btn share-session__btn--primary"
          :disabled="loading"
          @click="handleGenerate"
        >
          重新生成
        </button>
      </div>
    </template>
  </Dialog.View>
</template>
