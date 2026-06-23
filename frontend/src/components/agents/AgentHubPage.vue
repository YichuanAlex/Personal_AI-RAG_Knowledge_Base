<script setup lang="ts">
import { ref, computed } from 'vue'
import { Bot, User, ChevronDown, Sparkles, X, Check } from 'lucide-vue-next'
import { C } from '@/theme/colors'
import { type AgentTab } from '@/stores/shell'
import { AGENTS, PERSONAS } from '@/mock/data'
import TabBar from '@/components/shared/TabBar.vue'
import SearchBar from '@/components/shared/SearchBar.vue'
import AgentCard from './AgentCard.vue'

const tab = ref<AgentTab>('all')
const query = ref('')
const createMode = ref<'agent' | 'persona' | null>(null)
const createStep = ref(0)

// Build unified card list from agents + personas
const cards = computed(() => [
  ...AGENTS.map(item => ({
    ...item,
    kind: 'executors' as AgentTab,
    kindLabel: '智能体',
    statusLabel: item.status,
    recentActivity: '最近参与：Q3 竞品分析汇报 · 刚刚',
  })),
  ...PERSONAS.map(item => ({
    ...item,
    kind: 'personas' as AgentTab,
    kindLabel: '分身',
    statusLabel: '可用',
    recentActivity: '最近审阅：客户复盘邮件草稿 · 12 分钟前',
    tags: [...item.tags, item.tone],
    model: '',
  })),
])

const tabs = computed(() => [
  { id: 'all', label: '全部' },
  { id: 'executors', label: '执行智能体' },
  { id: 'personas', label: '数字分身' },
])

const filteredCards = computed(() => {
  return cards.value.filter(item => {
    const matchesTab = tab.value === 'all' || item.kind === tab.value
    const keyword = query.value.trim().toLowerCase()
    const matchesQuery = !keyword || `${item.name}${item.desc}${item.kindLabel}`.toLowerCase().includes(keyword)
    return matchesTab && matchesQuery
  })
})

// Create modal steps
const agentSteps = [
  {
    title: '基本信息',
    desc: '先让它在会话里容易被识别。',
    fields: [
      ['名称', '例如：市场情报雷达'],
      ['调用标识/编码', '例如：market-radar（可自动生成）'],
      ['一句话描述', '抓取竞品动态并形成简报'],
      ['欢迎语', '用户首次调用时怎么介绍自己'],
    ],
  },
  {
    title: '执行设定',
    desc: '对应后台应用智能体的 Prompt 与运行配置，但这里用任务语言表达。',
    fields: [
      ['任务目标 / Prompt 目标', '它应该稳定完成什么工作'],
      ['默认输出形式', '简报、表格、报告或待办'],
      ['需要确认的动作', '哪些动作需要先问用户'],
    ],
  },
  {
    title: '能力权限',
    desc: '选择它能调用的技能、连接器和沉淀位置。',
    fields: [
      ['可用技能', '网页检索、文档生成、数据透视'],
      ['可用连接器 / MCP 服务', '飞书、企业微信、GitHub 等'],
      ['默认权限策略', '选择默认的权限边界'],
    ],
  },
]

const personaSteps = [
  {
    title: '身份',
    desc: '对应分身管理里的身份设定，让它知道自己是谁。',
    fields: [
      ['分身名称', '例如：专业顾问'],
      ['角色身份', '商业分析与管理汇报顾问'],
      ['适用场景', '管理汇报、方案评审、风险判断'],
      ['对外介绍', '它在会话里如何介绍自己'],
    ],
  },
  {
    title: '表达',
    desc: '把人格表达、用户画像和回答边界整理成可理解的选项。',
    fields: [
      ['表达语气', '严谨克制、直接清晰'],
      ['关注重点', '结论先行、风险提示、行动建议'],
      ['不喜欢的表达/行为', '空泛表述、过度营销、未经验证的判断'],
      ['示例话术', '给它几句你认可的表达样例'],
    ],
  },
  {
    title: '知识与边界',
    desc: '绑定资料、技能和权限，决定它能看什么、能做什么。',
    fields: [
      ['知识资料', '绑定资料库、记忆或历史会话'],
      ['用户偏好/关注项目', '设定用户偏好和关注点'],
      ['行为准则', '回答原则、禁用行为和不确定处理'],
      ['默认权限策略', '选择默认的权限边界'],
      ['可用技能 / 工具入口', '选择可用的技能和工具'],
    ],
  },
]

const createSteps = computed(() => createMode.value === 'agent' ? agentSteps : personaSteps)
const currentCreateStep = computed(() => createSteps.value[createStep.value] ?? createSteps.value[0])

function startCreate(mode: 'agent' | 'persona') {
  createMode.value = mode
  createStep.value = 0
}

function closeCreate() {
  createMode.value = null
}
</script>

<template>
  <div class="page-root">
    <!-- Header -->
    <div class="mb-6 flex items-start justify-between">
      <div>
        <div class="flex items-center gap-3">
          <h2
            class="text-[22px] font-semibold"
            :style="{ color: C.text }"
          >
            智能体
          </h2>
          <div
            class="flex items-center gap-2.5 rounded-full border px-2.5 py-1 text-[11px]"
            :style="{ borderColor: C.border, background: C.panel, color: C.textDim }"
          >
            <span class="flex items-center gap-1"><Bot :size="10" /> 执行智能体 {{ AGENTS.length }}</span>
            <div class="h-2.5 w-px" :style="{ background: C.borderStrong }" />
            <span class="flex items-center gap-1"><User :size="10" /> 数字分身 {{ PERSONAS.length }}</span>
            <div class="h-2.5 w-px" :style="{ background: C.borderStrong }" />
            <span class="flex items-center gap-1">
              <span class="h-1.5 w-1.5 rounded-full" :style="{ background: '#28C840' }" />
              可用 {{ cards.filter(c => c.statusLabel !== '待授权' && c.statusLabel !== '需配置').length }}
            </span>
          </div>
        </div>
        <p class="mt-1.5 text-[13px]" :style="{ color: C.textMute }">
          管理执行特定任务的智能体和代表特定角色的数字分身
        </p>
      </div>
      <div class="flex gap-2">
        <button
          class="rounded-xl border px-4 py-2 text-[13px] font-medium transition-all hover:bg-black/5"
          :style="{ borderColor: C.borderStrong, background: C.panel, color: C.textDim }"
          @click="startCreate('persona')"
        >
          新建分身
        </button>
        <button
          class="rounded-xl px-4 py-2 text-[13px] font-medium transition-all hover:opacity-90"
          :style="{ background: C.text, color: '#fff' }"
          @click="startCreate('agent')"
        >
          新建智能体
        </button>
      </div>
    </div>

    <!-- Tab bar -->
    <div
      class="mb-4 flex items-center gap-6 border-b"
      :style="{ borderColor: C.border }"
    >
      <TabBar
        :tabs="tabs"
        :active-tab="tab"
        @update:active-tab="tab = ($event as AgentTab)"
      />
    </div>

    <!-- Search + status filter -->
    <div class="mb-4 flex items-center gap-3">
      <div class="w-64"><SearchBar v-model="query" /></div>
      <button
        class="flex h-8 items-center gap-1.5 rounded-md border px-3 text-[13px] transition-all hover:bg-black/5"
        :style="{ borderColor: C.border, color: C.textDim }"
      >
        全部状态
        <ChevronDown :size="13" class="ml-0.5 opacity-50" />
      </button>
    </div>

    <!-- Card grid -->
    <div class="flex-1 overflow-y-auto" style="scrollbar-width: none">
      <div class="grid grid-cols-3 xl:grid-cols-4 gap-4 pb-8">
        <AgentCard
          v-for="item in filteredCards"
          :key="`${item.kind}-${item.name}`"
          :name="item.name"
          :desc="item.desc"
          :tags="item.tags"
          :kind="item.kind"
          :kind-label="item.kindLabel"
          :status-label="item.statusLabel"
          :recent-activity="item.recentActivity"
          :space="item.space"
        />
      </div>
    </div>

    <!-- Create modal -->
    <Teleport to="body">
      <Transition name="modal">
        <div
          v-if="createMode"
          class="fixed inset-0 z-40 flex items-center justify-center bg-black/20 backdrop-blur-sm"
          @click.self="closeCreate"
        >
          <div
            class="flex max-h-[85vh] w-[680px] flex-col overflow-hidden rounded-2xl border shadow-2xl"
            :style="{ borderColor: C.border, background: C.panel }"
          >
            <!-- Modal header -->
            <div
              class="flex items-center justify-between border-b px-6 py-4"
              :style="{ borderColor: C.border }"
            >
              <h3 class="text-lg font-semibold" :style="{ color: C.text }">
                {{ createMode === 'agent' ? '新建执行智能体' : '新建数字分身' }}
              </h3>
              <button
                class="rounded-lg p-2 transition-all hover:bg-black/5"
                :style="{ color: C.textMute }"
                @click="closeCreate"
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
                  v-for="(step, index) in createSteps"
                  :key="step.title"
                  class="flex items-center gap-2"
                >
                  <div
                    class="flex h-6 w-6 items-center justify-center rounded-full text-xs font-medium"
                    :style="{
                      background: index === createStep ? C.text : index < createStep ? C.text : 'transparent',
                      color: index <= createStep ? '#fff' : C.textMute,
                      border: `1px solid ${index <= createStep ? C.text : C.borderStrong}`,
                    }"
                  >
                    <Check v-if="index < createStep" :size="12" />
                    <template v-else>{{ index + 1 }}</template>
                  </div>
                  <span
                    class="text-sm font-medium"
                    :style="{ color: index <= createStep ? C.text : C.textMute }"
                  >
                    {{ step.title }}
                  </span>
                  <div
                    v-if="index < createSteps.length - 1"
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
                  {{ currentCreateStep.title }}
                </h4>
                <p class="mt-1 text-sm" :style="{ color: C.textMute }">
                  {{ currentCreateStep.desc }}
                </p>
              </div>

              <div class="space-y-5">
                <label
                  v-for="[label, placeholder] in currentCreateStep.fields"
                  :key="label"
                  class="block"
                >
                  <span class="mb-2 block text-sm font-medium" :style="{ color: C.textDim }">
                    {{ label }}
                  </span>
                  <textarea
                    v-if="label.includes('描述') || label.includes('目标') || label.includes('话术') || label.includes('准则') || label.includes('介绍') || label.includes('行为')"
                    :placeholder="placeholder"
                    class="min-h-[100px] w-full resize-none rounded-xl border px-4 py-3 text-sm outline-none transition-all focus:border-black/30"
                    :style="{ borderColor: C.border, background: C.panelAlt, color: C.text }"
                  />
                  <input
                    v-else
                    type="text"
                    :placeholder="placeholder"
                    class="h-11 w-full rounded-xl border px-4 text-sm outline-none transition-all focus:border-black/30"
                    :style="{ borderColor: C.border, background: C.panelAlt, color: C.text }"
                  />
                </label>
              </div>

              <!-- Advanced config on last step -->
              <div
                v-if="createStep === createSteps.length - 1"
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
                  {{ createMode === 'agent'
                    ? '模型参数、版本号、Prompt 模板等后台字段默认收起，创建后可在管理中继续调整。'
                    : 'Markdown 配置、版本记录、内置工具和 A2UI 绑定默认收起，创建后可继续完善。'
                  }}
                </p>
              </div>
            </div>

            <!-- Modal footer -->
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
                  @click="closeCreate"
                >
                  取消
                </button>
                <button
                  v-if="createStep > 0"
                  class="rounded-xl border px-5 py-2 text-sm font-medium transition-all hover:bg-black/5"
                  :style="{ borderColor: C.borderStrong, background: C.panel, color: C.textMute }"
                  @click="createStep--"
                >
                  上一步
                </button>
                <button
                  v-if="createStep < createSteps.length - 1"
                  class="rounded-xl px-5 py-2 text-sm font-medium transition-all hover:opacity-90"
                  :style="{ background: C.text, color: '#fff' }"
                  @click="createStep++"
                >
                  下一步
                </button>
                <button
                  v-else
                  class="rounded-xl px-5 py-2 text-sm font-medium transition-all hover:opacity-90"
                  :style="{ background: C.text, color: '#fff' }"
                  @click="closeCreate"
                >
                  创建并打开
                </button>
              </div>
            </div>
          </div>
        </div>
      </Transition>
    </Teleport>
  </div>
</template>

<style scoped>
.page-root {
  display: flex;
  flex-direction: column;
  min-height: 0;
  overflow: hidden;
  width: 100%;
  height: 100%;
  background: var(--lx-main-bg);
  padding: 24px 32px;
}

.modal-enter-active {
  transition: opacity 0.2s ease-out;
}
.modal-leave-active {
  transition: opacity 0.15s ease-in;
}
.modal-enter-from,
.modal-leave-to {
  opacity: 0;
}
</style>
