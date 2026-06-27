<script setup lang="ts">
import { ref, computed, watch } from 'vue'
import { X, Check, ChevronDown, Sparkles } from 'lucide-vue-next'
import { C } from '@/theme/colors'

const props = defineProps<{ show: boolean }>()
const emit = defineEmits<{ close: [] }>()

const step = ref(0)

// Reset step when modal reopens
watch(() => props.show, (val) => {
  if (val) step.value = 0
})

const steps = [
  {
    title: '基本信息',
    desc: '先让它在会话里容易被识别。',
    fields: [
      { label: '名称', placeholder: '例如：市场情报雷达', textarea: false },
      { label: '调用标识/编码', placeholder: '例如：market-radar（可自动生成）', textarea: false },
      { label: '一句话描述', placeholder: '抓取竞品动态并形成简报', textarea: true },
      { label: '欢迎语', placeholder: '用户首次调用时怎么介绍自己', textarea: false },
    ],
  },
  {
    title: '执行设定',
    desc: '对应后台应用智能体的 Prompt 与运行配置，但这里用任务语言表达。',
    fields: [
      { label: '任务目标 / Prompt 目标', placeholder: '它应该稳定完成什么工作', textarea: true },
      { label: '默认输出形式', placeholder: '简报、表格、报告或待办', textarea: false },
      { label: '需要确认的动作', placeholder: '哪些动作需要先问用户', textarea: false },
    ],
  },
  {
    title: '能力权限',
    desc: '选择它能调用的技能、连接器和沉淀位置。',
    fields: [
      { label: '可用技能', placeholder: '网页检索、文档生成、数据透视', textarea: false },
      { label: '可用连接器 / MCP 服务', placeholder: '飞书、企业微信、GitHub 等', textarea: false },
      { label: '默认权限策略', placeholder: '选择默认的权限边界', textarea: false },
    ],
  },
]

const currentStep = computed(() => steps[step.value] ?? steps[0])
const isLastStep = computed(() => step.value === steps.length - 1)

// Form state
const form = ref({
  name: '',
  code: '',
  description: '',
  welcomeMessage: '',
  taskObjective: '',
  outputFormat: '',
  confirmationActions: '',
  skills: '',
  connectors: '',
  permissionPolicy: '',
})

function nextStep() {
  if (step.value < steps.length - 1) step.value++
}

function prevStep() {
  if (step.value > 0) step.value--
}

function handleCreate() {
  // TODO: submit form data to backend
  emit('close')
}

function handleClose() {
  emit('close')
}
</script>

<template>
  <Teleport to="body">
    <Transition name="modal">
      <div
        v-if="show"
        class="fixed inset-0 z-40 flex items-center justify-center bg-black/20 backdrop-blur-sm"
        @click.self="handleClose"
      >
        <div class="modal-card flex max-h-[85vh] w-[680px] flex-col overflow-hidden rounded-2xl border shadow-2xl"
          :style="{ borderColor: C.border, background: C.panel }"
          @click.stop
        >
          <!-- Header -->
          <div
            class="flex items-center justify-between border-b px-6 py-4"
            :style="{ borderColor: C.border }"
          >
            <h3 class="text-lg font-semibold" :style="{ color: C.text }">
              新建执行智能体
            </h3>
            <button
              class="rounded-lg p-2 transition-all hover:bg-black/5"
              :style="{ color: C.textMute }"
              @click="handleClose"
            >
              <X :size="16" />
            </button>
          </div>

          <!-- Step indicator -->
          <div
            class="border-b px-6 py-4"
            :style="{ borderColor: C.border, background: C.panelAlt }"
          >
            <div class="flex items-center justify-center gap-8">
              <div
                v-for="(s, index) in steps"
                :key="s.title"
                class="flex items-center gap-2"
              >
                <div
                  class="flex h-6 w-6 items-center justify-center rounded-full text-xs font-medium"
                  :style="{
                    background: index === step ? C.text : index < step ? C.text : 'transparent',
                    color: index <= step ? C.onDark : C.textMute,
                    border: `1px solid ${index <= step ? C.text : C.borderStrong}`,
                  }"
                >
                  <Check v-if="index < step" :size="12" />
                  <template v-else>{{ index + 1 }}</template>
                </div>
                <span
                  class="text-sm font-medium"
                  :style="{ color: index <= step ? C.text : C.textMute }"
                >
                  {{ s.title }}
                </span>
                <div
                  v-if="index < steps.length - 1"
                  class="ml-6 h-px w-8"
                  :style="{ background: C.borderStrong }"
                />
              </div>
            </div>
          </div>

          <!-- Step content -->
          <div class="flex-1 overflow-y-auto p-6" style="scrollbar-width: none">
            <div class="mb-6">
              <h4 class="text-base font-semibold" :style="{ color: C.text }">
                {{ currentStep.title }}
              </h4>
              <p class="mt-1 text-sm" :style="{ color: C.textMute }">
                {{ currentStep.desc }}
              </p>
            </div>

            <div class="space-y-5">
              <label
                v-for="field in currentStep.fields"
                :key="field.label"
                class="block"
              >
                <span class="mb-2 block text-sm font-medium" :style="{ color: C.textDim }">
                  {{ field.label }}
                </span>
                <textarea
                  v-if="field.textarea"
                  :placeholder="field.placeholder"
                  class="min-h-[100px] w-full resize-none rounded-xl border px-4 py-3 text-sm outline-none transition-all focus:border-black/30"
                  :style="{ borderColor: C.border, background: C.panelAlt, color: C.text }"
                />
                <input
                  v-else
                  type="text"
                  :placeholder="field.placeholder"
                  class="h-11 w-full rounded-xl border px-4 text-sm outline-none transition-all focus:border-black/30"
                  :style="{ borderColor: C.border, background: C.panelAlt, color: C.text }"
                />
              </label>
            </div>

            <!-- Advanced config on last step -->
            <div
              v-if="isLastStep"
              class="mt-6 rounded-xl border p-4"
              :style="{ borderColor: C.border, background: C.panel }"
            >
              <div class="flex cursor-pointer items-center justify-between">
                <span class="text-sm font-medium" :style="{ color: C.textDim }">
                  高级配置
                </span>
                <ChevronDown :size="16" :color="C.textFaint" />
              </div>
              <p class="mt-2 text-xs leading-5" :style="{ color: C.textMute }">
                模型参数、版本号、Prompt 模板等后台字段默认收起，创建后可在管理中继续调整。
              </p>
            </div>
          </div>

          <!-- Footer -->
          <div
            class="flex items-center justify-between border-t px-6 py-4"
            :style="{ borderColor: C.border, background: C.panelAlt }"
          >
            <div class="text-xs" :style="{ color: C.textMute }">
              <span class="flex items-center gap-1.5">
                <Sparkles :size="14" :color="C.accent" />
                创建后会自动生成专属数字空间，并可在卡片中进入查看。
              </span>
            </div>
            <div class="flex gap-3">
              <button
                class="rounded-xl border px-5 py-2 text-sm font-medium transition-all hover:bg-black/5"
                :style="{ borderColor: C.borderStrong, background: C.panel, color: C.textMute }"
                @click="handleClose"
              >
                取消
              </button>
              <button
                v-if="step > 0"
                class="rounded-xl border px-5 py-2 text-sm font-medium transition-all hover:bg-black/5"
                :style="{ borderColor: C.borderStrong, background: C.panel, color: C.textMute }"
                @click="prevStep"
              >
                上一步
              </button>
              <button
                v-if="!isLastStep"
                class="rounded-xl px-5 py-2 text-sm font-medium transition-all hover:opacity-90"
                :style="{ background: C.text, color: C.onDark }"
                @click="nextStep"
              >
                下一步
              </button>
              <button
                v-else
                class="rounded-xl px-5 py-2 text-sm font-medium transition-all hover:opacity-90"
                :style="{ background: C.text, color: C.onDark }"
                @click="handleCreate"
              >
                创建并打开
              </button>
            </div>
          </div>
        </div>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
/* Overlay animation */
.modal-enter-active {
  transition: opacity 0.25s ease-out;
}
.modal-leave-active {
  transition: opacity 0.15s ease-in;
}
.modal-enter-from,
.modal-leave-to {
  opacity: 0;
}

/* Card animation: translateY + scale + opacity */
.modal-enter-active .modal-card {
  transition: transform 0.25s ease-out, opacity 0.25s ease-out;
}
.modal-leave-active .modal-card {
  transition: transform 0.15s ease-in, opacity 0.15s ease-in;
}
.modal-enter-from .modal-card,
.modal-leave-to .modal-card {
  transform: translateY(20px) scale(0.95);
  opacity: 0;
}
</style>
