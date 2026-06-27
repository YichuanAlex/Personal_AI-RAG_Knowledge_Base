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
    title: '身份',
    desc: '对应分身管理里的身份设定，让它知道自己是谁。',
    fields: [
      { label: '分身名称', placeholder: '例如：专业顾问', textarea: false },
      { label: '角色身份', placeholder: '商业分析与管理汇报顾问', textarea: false },
      { label: '适用场景', placeholder: '管理汇报、方案评审、风险判断', textarea: false },
      { label: '对外介绍', placeholder: '它在会话里如何介绍自己', textarea: true },
    ],
  },
  {
    title: '表达',
    desc: '把人格表达、用户画像和回答边界整理成可理解的选项。',
    fields: [
      { label: '表达语气', placeholder: '严谨克制、直接清晰', textarea: false },
      { label: '关注重点', placeholder: '结论先行、风险提示、行动建议', textarea: false },
      { label: '不喜欢的表达/行为', placeholder: '空泛表述、过度营销、未经验证的判断', textarea: true },
      { label: '示例话术', placeholder: '给它几句你认可的表达样例', textarea: true },
    ],
  },
  {
    title: '知识与边界',
    desc: '绑定资料、技能和权限，决定它能看什么、能做什么。',
    fields: [
      { label: '知识资料', placeholder: '绑定资料库、记忆或历史会话', textarea: false },
      { label: '用户偏好/关注项目', placeholder: '设定用户偏好和关注点', textarea: false },
      { label: '行为准则', placeholder: '回答原则、禁用行为和不确定处理', textarea: true },
      { label: '默认权限策略', placeholder: '选择默认的权限边界', textarea: false },
      { label: '可用技能 / 工具入口', placeholder: '选择可用的技能和工具', textarea: false },
    ],
  },
]

const currentStep = computed(() => steps[step.value] ?? steps[0])
const isLastStep = computed(() => step.value === steps.length - 1)

// Form state
const form = ref({
  personaName: '',
  roleIdentity: '',
  applicableScenarios: '',
  introduction: '',
  tone: '',
  focusAreas: '',
  dislikedBehaviors: '',
  examplePhrases: '',
  knowledgeResources: '',
  userPreferences: '',
  behavioralGuidelines: '',
  permissionPolicy: '',
  availableSkills: '',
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
              新建数字分身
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
                Markdown 配置、版本记录、内置工具和 A2UI 绑定默认收起，创建后可继续完善。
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
