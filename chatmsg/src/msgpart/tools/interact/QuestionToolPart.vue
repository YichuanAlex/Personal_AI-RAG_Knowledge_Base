<template>
  <div data-component="ask-question-tool" class="flex flex-col gap-2">
    <!-- 向导式表单：pending 状态 -->
    <div v-if="pending" data-component="question-prompt" class="question-prompt" :class="{ 'interact-form-expired': isExpired }">
      <!-- 步骤指示器 Tabs（仅多题时显示） -->
      <div v-if="!isSingle" class="question-tabs">
        <div class="question-tabs__header">
          <div class="question-tabs__nav">
            <button
              v-for="(q, qi) in questions"
              :key="qi"
              :class="['question-tabs__item', { 'is-active': currentTab === qi, 'is-answered': (localAnswers[qi]?.length ?? 0) > 0 }]"
              @click="selectTab(qi)"
            >
              {{ q.header || q.question }}
            </button>
            <button
              :class="['question-tabs__item', { 'is-active': isConfirmTab }]"
              @click="selectTab(questions.length)"
            >
              确认
            </button>
          </div>
        </div>
      </div>

      <!-- 当前问题（非确认页） -->
      <div v-if="!isConfirmTab" class="question-body">
        <div class="question-body__text">
          {{ currentQuestion?.question }}
          <span v-if="currentQuestion?.multiple && currentType === 'choice'" class="question-body__hint">（可多选）</span>
        </div>

        <!-- 按 type 分发到不同子组件 -->
        <template v-if="currentType === 'choice'">
          <QuestionChoice
            :options="currentQuestion?.options ?? []"
            :picked-labels="localAnswers[currentTab] ?? []"
            :multiple="currentQuestion?.multiple ?? false"
            :is-editing="isEditing"
            :custom-input="customInput"
            @select="selectOption"
            @start-custom="startCustomInput"
            @submit-custom="submitCustomInput"
            @cancel-custom="cancelCustomInput"
            @update-custom-input="(val: string) => customInput = val"
          />
        </template>

        <template v-else-if="currentType === 'select'">
          <QuestionSelect
            :options="currentQuestion?.options ?? []"
            :custom="currentQuestion?.custom ?? true"
            :value="currentAnswerValue"
            @answer="handleTypedAnswer"
          />
        </template>

        <template v-else-if="currentType === 'date'">
          <QuestionDate
            :min-date="currentQuestion?.minDate"
            :max-date="currentQuestion?.maxDate"
            :value="currentAnswerValue"
            @answer="handleTypedAnswer"
          />
        </template>

        <template v-else-if="currentType === 'datetime'">
          <QuestionDatetime
            :min-date="currentQuestion?.minDate"
            :max-date="currentQuestion?.maxDate"
            :value="currentAnswerValue"
            @answer="handleTypedAnswer"
          />
        </template>

        <template v-else-if="currentType === 'time'">
          <QuestionTime
            :min-time="currentQuestion?.minTime"
            :max-time="currentQuestion?.maxTime"
            :value="currentAnswerValue"
            @answer="handleTypedAnswer"
          />
        </template>

        <template v-else-if="currentType === 'number'">
          <QuestionNumber
            :min="currentQuestion?.min"
            :max="currentQuestion?.max"
            :step="currentQuestion?.step ?? 1"
            :unit="currentQuestion?.unit"
            :value="currentAnswerValue"
            @answer="handleTypedAnswer"
          />
        </template>

        <template v-else-if="currentType === 'textarea'">
          <QuestionTextarea
            :placeholder="currentQuestion?.placeholder ?? '请输入'"
            :max-length="currentQuestion?.maxLength"
            :value="currentAnswerValue"
            @answer="handleTypedAnswer"
          />
        </template>
      </div>

      <!-- 确认页 -->
      <div v-if="isConfirmTab" class="question-review">
        <div class="question-review__title">请确认你的回答</div>
        <div v-for="(q, qi) in questions" :key="qi" class="question-review__item">
          <span class="question-review__label">{{ q.question }}</span>
          <span :class="['question-review__value', { 'is-empty': (localAnswers[qi]?.length ?? 0) === 0 }]">
            {{ (localAnswers[qi]?.length ?? 0) > 0 ? localAnswers[qi].join(', ') : '未回答' }}
          </span>
        </div>
      </div>

      <!-- 底部操作 -->
      <div class="question-actions">
        <button class="w3-btn w3-btn--default w3-btn--small" @click="handleDismiss">忽略</button>
        <template v-if="!isSingle">
          <button v-if="isConfirmTab" class="w3-btn w3-btn--primary w3-btn--small" @click="handleSubmit">提交</button>
          <button
            v-if="!isConfirmTab && currentQuestion?.multiple && currentType === 'choice'"
            class="w3-btn w3-btn--primary w3-btn--small"
            :disabled="(localAnswers[currentTab]?.length ?? 0) === 0"
            @click="nextTab"
          >
            下一步
          </button>
        </template>
      </div>
    </div>

    <!-- interact.asked 到达前：勿闪「已回答 0 个问题」 -->
    <div
      v-else-if="isWaitingForQuestionPayload"
      data-component="question-prompt-loading"
      class="question-prompt question-prompt--loading"
      aria-busy="true"
    />

    <!-- 已回复：常显答案卡片（主时间线交付物，非可折叠工具条） -->
    <div
      v-else-if="showAnsweredCard"
      data-component="ask-question-answered"
      class="ask-question-answered"
      :data-collapsed="answeredExpanded ? undefined : ''"
    >
      <button
        type="button"
        class="ask-question-answered__header"
        :aria-expanded="answeredExpanded"
        :aria-label="answeredExpanded ? collapseLabel : expandLabel"
        @click="answeredExpanded = !answeredExpanded"
      >
        <span class="ask-question-answered__mark" aria-hidden="true">
          <Icon name="circle-check" size="small" />
        </span>
        <div class="ask-question-answered__header-main">
          <span class="ask-question-answered__badge">{{ answeredBadge }}</span>
          <span class="ask-question-answered__meta">{{ answeredMeta }}</span>
          <span
            v-if="!answeredExpanded && collapsedPreview"
            class="ask-question-answered__preview"
          >{{ collapsedPreview }}</span>
        </div>
        <span class="ask-question-answered__chevron" aria-hidden="true">
          <Icon name="chevron-down" size="small" />
        </span>
      </button>

      <ul v-if="answeredExpanded && questions.length > 0" class="ask-question-answered__list">
        <li
          v-for="(q, i) in questions"
          :key="i"
          class="ask-question-answered__item"
        >
          <span class="ask-question-answered__question">{{ q.question }}</span>
          <span
            class="ask-question-answered__answer"
            :class="{ 'is-empty': formatAnswer(i) === '无回答' }"
          >{{ formatAnswer(i) }}</span>
        </li>
      </ul>

      <p v-if="answeredExpanded && !hasAnswers && output" class="ask-question-answered__fallback">{{ output }}</p>
    </div>

    <!-- hideDetails：过程区内仍用 BasicTool 折叠 -->
    <BasicTool
      v-else
      :icon="iconName"
      :hide-details="hideDetails"
      :force-open="forceOpen"
      :locked="locked"
      :default-open="defaultOpen"
      :trigger="triggerInfo"
    >
      <template #default>
        <div data-component="ask-question-answers" class="flex flex-col gap-2 px-3 py-2 text-sm">
          <div v-for="(q, i) in questions" :key="i" class="flex flex-col gap-0.5">
            <div class="text-zinc-500">{{ q.question }}</div>
            <div class="font-medium text-zinc-900">{{ formatAnswer(i) }}</div>
          </div>
          <div v-if="!hasAnswers && output" class="text-xs text-zinc-500">{{ output }}</div>
        </div>
      </template>
    </BasicTool>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, watch, nextTick } from "vue"
import { useI18n } from "../../../widget/context"
import BasicTool from "../shared/BasicTool.vue"
import { SessionDataContext, isInteractFormExpired, type QuestionRequestLite } from "../../../session/SessionDataContext"
import QuestionChoice from "./QuestionChoice.vue"
import QuestionSelect from "./QuestionSelect.vue"
import QuestionDate from "./QuestionDate.vue"
import QuestionDatetime from "./QuestionDatetime.vue"
import QuestionTime from "./QuestionTime.vue"
import QuestionNumber from "./QuestionNumber.vue"
import QuestionTextarea from "./QuestionTextarea.vue"
import Icon from "../../../widget/icon/Icon.vue"

type QuestionType = "choice" | "select" | "date" | "datetime" | "time" | "number" | "textarea"

interface QuestionInfo {
  question: string
  header: string
  type?: QuestionType
  options?: { label: string; description: string }[]
  multiple?: boolean
  custom?: boolean
  minDate?: string
  maxDate?: string
  minTime?: string
  maxTime?: string
  min?: number
  max?: number
  step?: number
  unit?: string
  placeholder?: string
  maxLength?: number
}

const props = withDefaults(
  defineProps<{
    tool: string
    input?: Record<string, any>
    metadata?: Record<string, any>
    output?: string
    status?: string
    hideDetails?: boolean
    forceOpen?: boolean
    locked?: boolean
    defaultOpen?: boolean
  }>(),
  {
    input: () => ({}),
    metadata: () => ({}),
    output: () => "",
    status: () => "running",
    hideDetails: false,
    forceOpen: false,
    locked: false,
    defaultOpen: false,
  },
)

const data = SessionDataContext.use()
const callID = computed<string | undefined>(() => props.metadata?.callID ?? props.input?.__callID)

const pendingRequest = computed<QuestionRequestLite | undefined>(() => {
  const buckets = data.store.question
  if (!buckets) return undefined
  for (const list of Object.values(buckets)) {
    for (const req of list) {
      if (callID.value && req.tool?.callID === callID.value) return req
      if (!callID.value && (req.questions ?? []).length > 0) return req
    }
  }
  return undefined
})

const questions = computed<QuestionInfo[]>(() => {
  const qs = pendingRequest.value?.questions ?? props.input?.questions
  return (Array.isArray(qs) ? qs : []) as QuestionInfo[]
})

/** store.question 或 tool input 已有题目即视为待填（与 await_surface 对齐） */
const pending = computed(() => {
  if (pendingRequest.value) return true
  const st = props.status
  if (st !== "running" && st !== "pending") return false
  return questions.value.length > 0
})

/** tool 已 running 但 interact.asked / input.questions 尚未就绪 */
const isWaitingForQuestionPayload = computed(() => {
  const st = props.status
  if (st !== "running" && st !== "pending") return false
  return !pending.value
})

/** 交互结束且无 pending 请求（同 SurfaceToolPart.isCompleted） */
const isCompleted = computed(() => props.status === "completed" && !pendingRequest.value)

const showAnsweredCard = computed(() => !props.hideDetails && isCompleted.value)

/** 表单是否已过期（存在比该表单更晚的用户消息，说明用户已跳过此表单） */
const isExpired = computed(() => {
  if (!pendingRequest.value) return false
  return isInteractFormExpired(
    data.store,
    pendingRequest.value.sessionID,
    pendingRequest.value.tool?.messageID,
  )
})

// 当前问题的 type，默认为 "choice"（向后兼容）
const currentType = computed<QuestionType>(() => (currentQuestion.value?.type ?? "choice") as QuestionType)

/** 当前 tab 已回答的值（用于回显到子组件） */
const currentAnswerValue = computed<string | undefined>(() => {
  const answers = localAnswers.value[currentTab.value]
  return answers?.[0] ?? undefined
})

const isSingle = computed(() => questions.value.length === 1 && questions.value[0]?.multiple !== true)

const currentTab = ref(0)
const localAnswers = ref<string[][]>([])
const customAnswers = ref<string[]>([])
const isEditing = ref(false)
const customInput = ref("")
const customInputRef = ref<HTMLInputElement | null>(null)

const isConfirmTab = computed(() => !isSingle.value && currentTab.value === questions.value.length)
const currentQuestion = computed(() => questions.value[currentTab.value])

function initWizard() {
  const qs = questions.value ?? []
  currentTab.value = 0
  localAnswers.value = qs.map(() => [])
  customAnswers.value = qs.map(() => "")
  isEditing.value = false
  customInput.value = ""
}

watch(questions, initWizard, { immediate: true })

function isOptionPicked(label: string): boolean {
  return (localAnswers.value[currentTab.value] ?? []).includes(label)
}

// ===== choice type：选项交互（原有逻辑，行为不变） =====

function selectOption(optIndex: number) {
  const q = currentQuestion.value
  if (!q) return
  const opts = q.options ?? []

  if (optIndex === opts.length) { isEditing.value = true; return }

  const opt = opts[optIndex]
  if (!opt) return

  if (q.multiple) {
    const current = [...(localAnswers.value[currentTab.value] ?? [])]
    const idx = current.indexOf(opt.label)
    if (idx >= 0) current.splice(idx, 1)
    else current.push(opt.label)
    localAnswers.value[currentTab.value] = current
  } else {
    localAnswers.value[currentTab.value] = [opt.label]
    if (isSingle.value) { submitAnswer([[opt.label]]); return }
    nextTab()
  }
}

const isCustomPicked = computed(() => {
  const value = customInput.value.trim()
  if (!value) return false
  return (localAnswers.value[currentTab.value] ?? []).includes(value)
})

function startCustomInput() { isEditing.value = true; nextTick(() => customInputRef.value?.focus()) }
function cancelCustomInput() { isEditing.value = false; customInput.value = "" }

function submitCustomInput(value: string) {
  if (!value) { isEditing.value = false; return }

  const q = currentQuestion.value
  if (q?.multiple) {
    const current = [...(localAnswers.value[currentTab.value] ?? [])]
    if (!current.includes(value)) current.push(value)
    localAnswers.value[currentTab.value] = current
    isEditing.value = false
    customInput.value = ""
  } else {
    localAnswers.value[currentTab.value] = [value]
    customAnswers.value[currentTab.value] = value
    if (isSingle.value) { submitAnswer([[value]]); return }
    isEditing.value = false
    customInput.value = ""
    nextTab()
  }
}

// ===== 非 choice type：自动提交/推进 =====

function handleTypedAnswer(answer: string[]) {
  localAnswers.value[currentTab.value] = answer
  if (isSingle.value) {
    submitAnswer([answer])
  } else {
    nextTab()
  }
}

// ===== 通用导航 =====

function selectTab(index: number) { currentTab.value = index; isEditing.value = false; customInput.value = "" }
function nextTab() { if (currentTab.value < questions.value.length) selectTab(currentTab.value + 1) }

const submittedAnswers = ref<string[][]>([])

function buildAnswers(): string[][] {
  return questions.value.map((_, i) => localAnswers.value[i] ?? [])
}

function submitAnswer(answers: string[][]) {
  if (!pendingRequest.value) return
  const requestID = pendingRequest.value.id
  const sessionID = pendingRequest.value.sessionID
  submittedAnswers.value = answers
  if (sessionID && data.store.question?.[sessionID]) {
    const idx = data.store.question[sessionID].findIndex((q) => q.id === requestID)
    if (idx >= 0) data.store.question[sessionID].splice(idx, 1)
  }
  data.replyToQuestion?.({ requestID, answers })
}

function handleSubmit() { if (pendingRequest.value) submitAnswer(buildAnswers()) }

function handleDismiss() {
  if (!pendingRequest.value) return
  const requestID = pendingRequest.value.id
  const sessionID = pendingRequest.value.sessionID
  if (sessionID && data.store.question?.[sessionID]) {
    const idx = data.store.question[sessionID].findIndex((q) => q.id === requestID)
    if (idx >= 0) data.store.question[sessionID].splice(idx, 1)
  }
  data.rejectQuestion?.({ requestID })
}

const hasAnswers = computed(() => {
  const answers = props.metadata?.answers
  return (Array.isArray(answers) && answers.length > 0) || submittedAnswers.value.length > 0
})

function formatAnswer(i: number): string {
  if (submittedAnswers.value[i] && submittedAnswers.value[i].length > 0) return submittedAnswers.value[i].join(", ")
  const answers = props.metadata?.answers as Array<string[]> | undefined
  if (!answers || !answers[i] || answers[i].length === 0) return "无回答"
  return answers[i].join(", ")
}

const { t } = useI18n()

const answeredExpanded = ref(false)

const expandLabel = computed(() => t("ui.tool.askQuestion.expand"))
const collapseLabel = computed(() => t("ui.tool.askQuestion.collapse"))

const collapsedPreview = computed(() => {
  if (questions.value.length === 0) return undefined
  const first = formatAnswer(0)
  if (!first || first === "无回答") return undefined
  return first
})

const answeredBadge = computed(() => t("ui.tool.askQuestion.badgeAnswered"))
const answeredMeta = computed(() =>
  t("ui.tool.askQuestion.subtitleAnswered", { count: questions.value.length }),
)

const iconName = computed(() => "bubble-5")
const triggerInfo = computed(() => {
  const count = questions.value.length
  const subtitle =
    props.status === "completed"
      ? t("ui.tool.askQuestion.subtitleAnswered", { count })
      : t("ui.tool.askQuestion.subtitlePending", { count })
  return {
    title: t("ui.tool.askQuestion"),
    subtitle,
    titleClass: "text-sm font-medium text-zinc-900",
    subtitleClass: "text-xs text-zinc-500",
  }
})
</script>

<style scoped>
/* ===== win-design-next 设计令牌（来自 win_design/packages/theme-chalk/src/common/var.scss） ===== */
/* 主色 #2d5afa, 边框 #c9c9c9, 圆角 4px/2px, 字号 14px/12px */

/* ---------- 表单容器（外框由 tool-part-wrapper 的 shadow 承担，此处不再叠边框） ---------- */
.question-prompt {
  background: #fff;
  border: none;
  border-radius: 0;
  box-shadow: none;
}

.question-prompt--loading {
  min-height: 2.5rem;
}

.interact-form-expired {
  position: relative;
  opacity: 0.5;
  pointer-events: none;
  user-select: none;
}

/* ---------- Tabs（参考 tabs.scss） ---------- */
.question-tabs__header {
  padding: 0;
  position: relative;
  margin: 0;
}

.question-tabs__header::after {
  content: "";
  position: absolute;
  left: 0;
  bottom: 0;
  width: 100%;
  height: 1px;
  background: #c9c9c9;
}

.question-tabs__nav {
  display: flex;
  position: relative;
  z-index: 1;
}

.question-tabs__item {
  padding: 0 16px;
  height: 36px;
  box-sizing: border-box;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: var(--font-size-base);
  font-weight: 500;
  color: #000;
  background: none;
  border: none;
  border-radius: 0;
  cursor: pointer;
  position: relative;
  outline: none;
  transition: color 0.2s;
  white-space: nowrap;
}

.question-tabs__item:hover {
  color: #2d5afa;
}

.question-tabs__item.is-active {
  color: #2d5afa;
}

.question-tabs__item.is-active::after {
  content: "";
  position: absolute;
  bottom: 0;
  left: 0;
  right: 0;
  height: 3px;
  background: #2d5afa;
  z-index: 2;
}

.question-tabs__item.is-answered::before {
  content: "✓";
  margin-right: 4px;
  font-size: var(--font-size-base);
  color: #2d5afa;
}

/* ---------- 问题内容 ---------- */
.question-body {
  padding: 16px 16px 12px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.question-body__text {
  font-size: var(--font-size-base);
  line-height: 1.6;
  color: #000;
}

.question-body__hint {
  color: #999;
  font-size: var(--font-size-base);
}

/* ---------- 选项列表 ---------- */
.question-options {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

/* ---------- 选项卡片（checkbox 风格指示器，来自 checkbox.scss） ---------- */
.question-option {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  width: 100%;
  padding: 10px 12px;
  font-size: var(--font-size-base);
  text-align: left;
  background: #fff;
  border: 1px solid #c9c9c9;
  border-radius: 4px;
  cursor: pointer;
  outline: none;
  transition: border-color 0.2s, background-color 0.2s;
}

.question-option:hover {
  border-color: #2d5afa;
}

.question-option.is-picked {
  border-color: #2d5afa;
  background: rgba(45, 90, 250, 0.04);
}

/* Checkbox 指示器（14px, 2px border, 2px radius） */
.question-option__check {
  display: inline-block;
  flex-shrink: 0;
  width: 14px;
  height: 14px;
  margin-top: 1px;
  border: 2px solid #c9c9c9;
  border-radius: 2px;
  background: #fff;
  position: relative;
  transition: border-color 0.2s, background-color 0.2s;
}

.question-option:hover .question-option__check {
  border-color: #2d5afa;
}

.question-option__check.is-checked {
  border-color: #2d5afa;
  background: #2d5afa;
}

.question-option__check.is-checked::after {
  content: "";
  position: absolute;
  left: 2px;
  top: -1px;
  width: 4px;
  height: 7px;
  border: 2px solid #fff;
  border-left: 0;
  border-top: 0;
  transform: rotate(45deg);
}

/* 选项文字 */
.question-option__body {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.question-option__label {
  font-size: var(--font-size-base);
  font-weight: 500;
  color: #000;
  line-height: 1.4;
}

.question-option.is-picked .question-option__label {
  color: #2d5afa;
}

.question-option__desc {
  font-size: var(--font-size-base);
  color: #999;
  line-height: 1.4;
}

/* ---------- 自定义输入 ---------- */
.question-custom {
  display: flex;
  gap: 8px;
  align-items: center;
  padding-left: 22px;
}

.question-custom__input {
  flex: 1;
  height: 32px;
  padding: 0 8px;
  font-size: var(--font-size-base);
  color: #000;
  background: var(--surface-raised-base, #fff);
  border: 1px solid var(--border-weaker-base, #e5e5e5);
  border-radius: 4px;
  outline: none;
  transition: border-color 0.2s, box-shadow 0.2s;
}

.question-custom__input::placeholder {
  color: #999;
}

.question-custom__input:hover {
  border-color: #2d5afa;
}

.question-custom__input:focus {
  border-color: #2d5afa;
  box-shadow: 0 0 0 2px rgba(45, 90, 250, 0.2);
}

/* ---------- 确认页 ---------- */
.question-review {
  padding: 16px 16px 12px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.question-review__title {
  font-size: var(--font-size-base);
  font-weight: 500;
  color: #000;
}

.question-review__item {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.question-review__label {
  font-size: var(--font-size-base);
  color: #999;
}

.question-review__value {
  font-size: var(--font-size-base);
  font-weight: 500;
  color: #000;
}

.question-review__value.is-empty {
  font-weight: 400;
  color: #999;
}

/* ---------- 底部操作 ---------- */
.question-actions {
  display: flex;
  gap: 8px;
  padding: 12px 16px;
  border-top: 1px solid #e9e9e9;
}

/* ===== w3-button（精确匹配 button.scss） ===== */
.w3-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  line-height: 1;
  white-space: nowrap;
  cursor: pointer;
  font-weight: 500;
  border-radius: 4px;
  outline: none;
  transition: color 0.1s, border-color 0.1s, background-color 0.1s;
  border: 1px solid #c9c9c9;
  background: #fff;
  color: #000;
}

.w3-btn--small {
  height: 28px;
  padding: 7px 12px;
  font-size: var(--font-size-base);
}

.w3-btn--primary {
  color: #fff;
  background: #2d5afa;
  border-color: #2d5afa;
}

.w3-btn--primary:hover {
  background: #5175f4;
  border-color: #5175f4;
}

.w3-btn--primary:active {
  background: #1d39c4;
  border-color: #1d39c4;
}

.w3-btn--default:hover {
  color: #2d5afa;
  border-color: #2d5afa;
  background: #eaeefe;
}

.w3-btn--default:active {
  color: #2d5afa;
  border-color: #2d5afa;
  background: #eaeefe;
}

.w3-btn:focus-visible {
  outline: 2px solid rgba(45, 90, 250, 0.2);
  outline-offset: 1px;
}

.w3-btn:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

.w3-btn--default:disabled,
.w3-btn--default:disabled:hover {
  color: #999;
  background: #e9e9e9;
  border-color: #c9c9c9;
}
</style>