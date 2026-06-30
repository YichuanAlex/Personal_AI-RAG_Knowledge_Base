import { ref, type Ref } from "vue"
import type { UserMessage } from "../shared/sdk"
import type { SessionDataStore } from "../session/SessionDataContext"
import type { PromptPartBody } from "./chatUploadParts"
import type { PromptGroup } from "../session/promptGroup"

export interface PromptModelOpts {
  agent: string
  model: { providerID: string; modelID: string }
}

/** 宿主注入：HTTP 调用（可由 demo 在创建 sse 后补全 transport） */
export interface PromptSubmitTransport {
  postPrompt: (
    sessionId: string,
    directory: string,
    legacyTextSummary: string,
    opts: PromptModelOpts,
    partsOverride?: PromptPartBody[],
    group?: PromptGroup | null,
  ) => Promise<void>
  abortApi: (sessionId: string, directory: string) => Promise<void>
}

/** 单次 submit / abort 运行时所取的会话上下文 */
export interface PromptSubmitRuntimeDeps {
  sessionId: string | undefined
  directory: string | undefined
  store: SessionDataStore
  agent: string
  model: { providerID: string; modelID: string }
}

function optimisticPartsFromBodies(parts: PromptPartBody[], oid: string, sid: string): unknown[] {
  const t0 = Date.now()
  return parts.map((p, i) => {
    const id = `part-${t0}-${i}`
    if (p.type === "text") {
      return { id, messageID: oid, sessionID: sid, type: "text", text: p.text }
    }
    return {
      id,
      messageID: oid,
      sessionID: sid,
      type: "file",
      mime: p.mime,
      url: p.url,
      filename: p.filename,
      source: p.source,
    }
  })
}

const noopAsync = async () => {}

/**
 * 会话内 prompt 提交与 abort 的流程编排（乐观更新、状态位、watchdog）。
 * 具体 HTTP/SSE 行为通过 {@link PromptSubmitTransport} 注入。
 */
/** abort 后忽略 SSE session.status=busy 的时长（覆盖 16ms 合并窗口后的迟到事件） */
const ABORT_BUSY_SUPPRESS_MS = 4000

export class PromptSubmitHandler {
  readonly sending: Ref<boolean>
  readonly aborting: Ref<boolean>
  readonly lastError: Ref<string | null>
  transport: PromptSubmitTransport
  private sendingWatchdog: ReturnType<typeof setTimeout> | undefined
  /** 用户点击停止后一段时间内拒绝 busy 回写 store */
  private suppressSessionBusyUntil = 0

  constructor(transport?: Partial<PromptSubmitTransport>) {
    this.sending = ref(false)
    this.aborting = ref(false)
    this.lastError = ref(null)
    this.transport = {
      postPrompt: transport?.postPrompt ?? noopAsync,
      abortApi: transport?.abortApi ?? noopAsync,
    }
  }

  setTransport(partial: Partial<PromptSubmitTransport>): void {
    Object.assign(this.transport, partial)
  }

  clearWatchdog(): void {
    clearTimeout(this.sendingWatchdog)
    this.sendingWatchdog = undefined
  }

  /** 用户 Stop 后：忽略迟到的 session.status busy，避免 UI 反复进入工作中 */
  shouldSuppressSessionBusy(): boolean {
    return this.aborting.value || Date.now() < this.suppressSessionBusyUntil
  }

  /** SSE 收到会话 idle 时由宿主调用，与 demo 原 onSessionIdle 语义一致 */
  onSessionIdle(): void {
    this.sending.value = false
    this.clearWatchdog()
  }

  /** SSE 收到会话 busy 时恢复发送中态（handoff / 迟到 busy 修正误 idle） */
  onSessionBusy(): void {
    if (this.aborting.value || this.shouldSuppressSessionBusy()) return
    this.sending.value = true
  }

  /**
   * 提交任意 `parts`（须与后端 `prompt_async` schema 一致）。
   * 成功发起请求后调用 `onSuccessClearPending`；失败时回滚乐观消息并 `onFailureRestore`。
   */
  async submitParts(
    parts: PromptPartBody[],
    d: PromptSubmitRuntimeDeps,
    options?: {
      onSuccessClearPending?: () => void
      onFailureRestore?: () => void
      group?: PromptGroup | null
    },
  ): Promise<void> {
    const sid = d.sessionId
    const dir = d.directory

    // Cross-validate: if store says idle but sending.value is still true,
    // reset it — the SSE idle event may have been lost or filtered out,
    // leaving sending stuck and silently blocking all subsequent prompts.
    const currentStatus = sid ? d.store.session_status[sid] : undefined
    if (currentStatus && currentStatus.type === "idle" && this.sending.value) {
      console.warn("[submitParts] sending stuck while session idle — resetting")
      this.sending.value = false
      this.clearWatchdog()
    }

    if (parts.length === 0 || this.sending.value || this.aborting.value || !sid || !dir) {
      if (parts.length > 0 && (this.sending.value || this.aborting.value)) {
        console.warn("[submitParts] blocked by guard", {
          sending: this.sending.value,
          aborting: this.aborting.value,
          sid,
          dir,
          statusType: currentStatus?.type,
        })
      }
      return
    }

    const hasPayload = parts.some(
      (p) => p.type === "file" || (p.type === "text" && p.text.trim().length > 0),
    )
    if (!hasPayload) return

    this.sending.value = true
    this.lastError.value = null
    d.store.session_status[sid] = { type: "busy" }

    const oid = `optimistic-${Date.now()}`
    d.store.message[sid] = [
      ...(d.store.message[sid] ?? []),
      {
        id: oid,
        sessionID: sid,
        role: "user",
        time: { created: Date.now() },
        agent: d.agent,
        model: { providerID: d.model.providerID, modelID: d.model.modelID },
      } as UserMessage,
    ]
    d.store.part[oid] = optimisticPartsFromBodies(parts, oid, sid) as never[]

    const summary =
      [...parts].reverse().find((p): p is { type: "text"; text: string } => p.type === "text")?.text?.trim() ?? ""

    try {
      await this.transport.postPrompt(sid, dir, summary, {
        agent: d.agent,
        model: { providerID: d.model.providerID, modelID: d.model.modelID },
      }, parts, options?.group ?? null)
      options?.onSuccessClearPending?.()
      const pre = (d.store.message[sid] ?? []).length
      this.clearWatchdog()
      this.sendingWatchdog = setTimeout(() => {
        if ((d.store.message[sid] ?? []).length <= pre && this.sending.value) {
          this.sending.value = false
          d.store.session_status[sid] = { type: "idle" }
        }
      }, 30000)
    } catch (e) {
      this.lastError.value = e instanceof Error ? e.message : String(e)
      this.sending.value = false
      d.store.message[sid] = (d.store.message[sid] ?? []).filter((m) => m.id !== oid)
      delete d.store.part[oid]
      options?.onFailureRestore?.()
    }
  }

  async submit(text: string, d: PromptSubmitRuntimeDeps): Promise<void> {
    const t = text.trim()
    if (!t || this.sending.value || this.aborting.value || !d.sessionId || !d.directory) return
    await this.submitParts([{ type: "text", text: t }], d)
  }

  async abort(d: PromptSubmitRuntimeDeps): Promise<void> {
    const sid = d.sessionId
    const dir = d.directory
    if (!sid || !dir) return

    this.clearWatchdog()
    this.suppressSessionBusyUntil = Date.now() + ABORT_BUSY_SUPPRESS_MS
    /** 乐观收敛：不等待 HTTP/SSE，避免 stop 后 busy 闪烁或二次点击被 aborting 挡住 */
    this.sending.value = false
    d.store.session_status[sid] = { type: "idle" }

    if (this.aborting.value) return

    this.aborting.value = true
    try {
      await this.transport.abortApi(sid, dir)
    } catch (e) {
      console.error("[abort] 调用后端 abort API 失败:", e instanceof Error ? e.message : String(e))
      window.alert("停止请求发送失败，后端 AI 可能仍在运行，请稍后重试")
      /** API 失败：取消 busy 抑制，恢复与后端一致的状态供用户重试 */
      this.suppressSessionBusyUntil = 0
      const st = d.store.session_status[sid]
      if (!st || st.type === "idle") {
        d.store.session_status[sid] = { type: "busy" }
      }
      this.sending.value = d.store.session_status[sid]?.type !== "idle"
    } finally {
      this.aborting.value = false
    }
  }
}
