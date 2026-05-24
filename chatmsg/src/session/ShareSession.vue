<script setup lang="ts">
import { ref } from "vue"
import { Dialog, useDialog } from "../widget/dialog/Dialog"
import { Button } from "../widget/button/Button"
import { ToastArk } from "../widget/toast/ToastArk"
import { BackendUrl } from "../shared/utils/BackendUrl"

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
const allowContinueAsk = ref(props.allowContinueAsk ?? false)
const result = ref<{ url: string; shareCode: string } | null>(
  props.url ? { url: props.url, shareCode: props.shareCode ?? "" } : null,
)

const generated = () => !!result.value
const copiedKey = ref<string | null>(null)
let copiedTimer: ReturnType<typeof setTimeout> | undefined

function handleCopy(text: string, _label: string, key: string) {
  navigator.clipboard.writeText(text).then(
    () => {
      copiedKey.value = key
      clearTimeout(copiedTimer)
      copiedTimer = setTimeout(() => {
        copiedKey.value = null
      }, 1500)
    },
    () => ToastArk.showToast({ title: "复制失败", variant: "error" }),
  )
}

async function handleGenerate() {
  if (!props.sessionId) return
  loading.value = true
  try {
    const createRes = await fetch(`${BackendUrl.getHttpApiBase()}/share`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        sessionID: props.sessionId,
        user_id: props.userId ?? "",
        message_id: props.userMessageId ?? undefined,
        allow_continue_ask: allowContinueAsk.value,
      }),
    })
    if (!createRes.ok) {
      const err = (await createRes.json().catch(() => ({}))) as { error?: string }
      throw new Error(err.error ?? "创建分享失败")
    }
    const data = (await createRes.json()) as {
      id: string
      share_code?: string
      url: string
      allow_continue_ask?: boolean
    }
    const shareUrl = props.userMessageId
      ? `${data.url}?userMessageID=${encodeURIComponent(props.userMessageId)}`
      : data.url
    result.value = {
      url: shareUrl,
      shareCode: data.share_code ?? data.id,
    }
  } catch (e) {
    ToastArk.showToast({
      title: "生成分享链接失败",
      description: e instanceof Error ? e.message : String(e),
      variant: "error",
    })
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <Dialog.View title="会话分享" fit :container-style="containerStyle ?? {}">
    <div class="flex flex-col gap-4 pl-6 pr-2.5 pb-3">
      <div class="flex flex-col gap-1">
        <span class="text-12-medium text-text-strong">分享码</span>
        <div class="flex gap-2">
          <input
            type="text"
            readonly
            :value="result?.shareCode ?? ''"
            placeholder="点击「生成链接」获取"
            class="flex-1 px-3 py-2 rounded-lg border border-border-weak-base bg-background-base text-12 text-text-strong placeholder:text-text-weaker"
          />
          <Button.View
            variant="secondary"
            size="large"
            :disabled="!generated()"
            @click="result && handleCopy(result.shareCode, '分享码', 'code')"
          >
            {{ copiedKey === "code" ? "已复制" : "复制" }}
          </Button.View>
        </div>
        <span class="text-11 text-text-subtle"> 他人可通过此码将分享保存到自己的「分享会话」列表 </span>
      </div>

      <div class="flex flex-col gap-1">
        <span class="text-12-medium text-text-strong">分享链接</span>
        <div class="flex gap-2">
          <input
            type="text"
            readonly
            :value="result?.url ?? ''"
            placeholder="点击「生成链接」获取"
            class="flex-1 px-3 py-2 rounded-lg border border-border-weak-base bg-background-base text-12 text-text-strong placeholder:text-text-weaker"
          />
          <Button.View
            variant="secondary"
            size="large"
            :disabled="!generated()"
            @click="result && handleCopy(result.url, '链接', 'url')"
          >
            {{ copiedKey === "url" ? "已复制" : "复制链接" }}
          </Button.View>
        </div>
        <span v-if="generated()" class="text-11 text-text-subtle">链接已生成，可复制给他人查看</span>
      </div>

      <div class="flex justify-end gap-2">
        <template v-if="!generated()">
          <Button.View variant="primary" size="large" :disabled="loading" @click="handleGenerate">
            {{ loading ? "正在生成..." : "生成链接" }}
          </Button.View>
        </template>
        <template v-else>
          <Button.View
            variant="secondary"
            size="large"
            @click="
              result &&
                handleCopy(`分享码：${result.shareCode}\n分享链接：${result.url}`, '分享信息', 'all')
            "
          >
            {{ copiedKey === "all" ? "已复制" : "一键复制" }}
          </Button.View>
        </template>
        <Button.View variant="secondary" size="large" @click="dialogApi.close()"> 关闭 </Button.View>
      </div>
    </div>
  </Dialog.View>
</template>
