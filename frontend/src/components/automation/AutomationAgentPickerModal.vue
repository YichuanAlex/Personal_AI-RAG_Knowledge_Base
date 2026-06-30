<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { Bot, User, X, Loader2 } from 'lucide-vue-next'
import { ElMessage } from 'element-plus'
import { C } from '@/theme/colors'
import {
  type AgentCardData,
  type LocalItem,
  agentrtPickerAgentName,
  fetchLocalList,
} from '@/api/agentHubApi'
import { useUserStore } from '@/stores/user'
import TabBar from '@/components/shared/TabBar.vue'
import SearchBar from '@/components/shared/SearchBar.vue'

const props = withDefaults(
  defineProps<{
    show: boolean
    hint?: string
  }>(),
  {
    hint: '仅可选择本地创建的智能体/分身，定时任务将写入其 .agent/jobs 目录',
  },
)

const emit = defineEmits<{
  close: []
  confirm: [card: AgentCardData]
}>()

type PickerTab = 'agent' | 'avatar'

const userStore = useUserStore()
const tab = ref<PickerTab>('agent')
const query = ref('')
const loading = ref(false)
const cards = ref<AgentCardData[]>([])
const selectedId = ref<string | null>(null)

const tabs = computed(() => [
  { id: 'agent', label: `智能体 (${agentCount.value})` },
  { id: 'avatar', label: `分身 (${avatarCount.value})` },
])

const agentCount = computed(() => cards.value.filter((c) => c.kind === 'agent').length)
const avatarCount = computed(() => cards.value.filter((c) => c.kind === 'avatar').length)

const filteredCards = computed(() => {
  const keyword = query.value.trim().toLowerCase()
  return cards.value
    .filter((c) => c.kind === tab.value)
    .filter((c) => {
      if (!keyword) return true
      return `${c.name}${c.code}${c.description}${c.id}`.toLowerCase().includes(keyword)
    })
})

const selectedCard = computed(() =>
  cards.value.find((c) => c.id === selectedId.value) ?? null,
)

function localItemToCard(item: LocalItem): AgentCardData {
  return {
    id: item.id,
    code: item.id,
    resourceId: item.kind === 'avatar' ? (item.instanceId?.trim() || item.id) : item.id,
    name: item.name,
    description: item.description ?? '',
    kind: item.kind,
    source: 'local',
    syncedFromCenter: item.syncedFromCenter,
    sourceHint: item.syncedFromCenter ? '中心召唤' : '本地创建',
  }
}

async function loadCards() {
  loading.value = true
  try {
    userStore.init()
    const list = await fetchLocalList(userStore.requireUserCode())
    cards.value = list
      .filter((item) => !item.syncedFromCenter)
      .map(localItemToCard)
    if (selectedId.value && !cards.value.some((c) => c.id === selectedId.value)) {
      selectedId.value = null
    }
    if (!cards.value.some((c) => c.kind === tab.value)) {
      tab.value = agentCount.value > 0 ? 'agent' : 'avatar'
    }
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '加载智能体列表失败')
    cards.value = []
  } finally {
    loading.value = false
  }
}

watch(
  () => props.show,
  (visible) => {
    if (!visible) return
    query.value = ''
    selectedId.value = null
    tab.value = 'agent'
    void loadCards()
  },
)

function handleClose() {
  emit('close')
}

function handleConfirm() {
  const card = selectedCard.value
  if (!card) {
    ElMessage.warning('请选择智能体或分身')
    return
  }
  emit('confirm', card)
}

function selectCard(card: AgentCardData) {
  selectedId.value = card.id
}

function subtitle(card: AgentCardData): string {
  return agentrtPickerAgentName(card)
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
        <div
          class="modal-card flex max-h-[85vh] w-[560px] flex-col overflow-hidden rounded-2xl border shadow-2xl"
          :style="{ borderColor: C.border, background: C.panel }"
          @click.stop
        >
          <div
            class="flex items-center justify-between border-b px-6 py-4"
            :style="{ borderColor: C.border }"
          >
            <div>
              <h3 class="text-lg font-semibold" :style="{ color: C.text }">
                选择智能体或分身
              </h3>
              <p class="mt-1 text-xs" :style="{ color: C.textMute }">
                {{ hint }}
              </p>
            </div>
            <button
              class="rounded-lg p-2 transition-all hover:bg-black/5"
              :style="{ color: C.textMute }"
              @click="handleClose"
            >
              <X :size="16" />
            </button>
          </div>

          <div class="border-b px-6 py-3" :style="{ borderColor: C.border }">
            <TabBar v-model:active-tab="tab" :tabs="tabs" />
            <div class="mt-3">
              <SearchBar v-model="query" placeholder="搜索名称或标识" />
            </div>
          </div>

          <div class="flex-1 overflow-y-auto px-4 py-3">
            <div
              v-if="loading"
              class="flex items-center justify-center gap-2 py-12 text-sm"
              :style="{ color: C.textMute }"
            >
              <Loader2 :size="16" class="animate-spin" />
              加载中…
            </div>

            <div
              v-else-if="filteredCards.length === 0"
              class="py-12 text-center text-sm"
              :style="{ color: C.textMute }"
            >
              {{ tab === 'agent' ? '暂无本地创建的智能体' : '暂无本地创建的分身' }}
            </div>

            <div v-else class="space-y-2">
              <button
                v-for="card in filteredCards"
                :key="card.id"
                type="button"
                class="flex w-full items-center gap-3 rounded-xl border px-3 py-3 text-left transition-all"
                :style="{
                  borderColor: selectedId === card.id ? C.accent : C.border,
                  background: selectedId === card.id ? C.accentSoft : C.panelAlt,
                }"
                @click="selectCard(card)"
              >
                <div
                  class="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg"
                  :style="{
                    background: card.kind === 'agent' ? 'rgba(24,33,22,0.06)' : 'rgba(99,102,241,0.08)',
                    color: card.kind === 'agent' ? C.text : C.accent,
                  }"
                >
                  <Bot v-if="card.kind === 'agent'" :size="16" />
                  <User v-else :size="16" />
                </div>
                <div class="min-w-0 flex-1">
                  <div class="truncate text-sm font-medium" :style="{ color: C.text }">
                    {{ card.name }}
                  </div>
                  <div class="truncate text-xs" :style="{ color: C.textMute }">
                    {{ subtitle(card) }}
                  </div>
                </div>
              </button>
            </div>
          </div>

          <div
            class="flex items-center justify-end gap-2 border-t px-6 py-4"
            :style="{ borderColor: C.border }"
          >
            <button
              class="rounded-xl border px-4 py-2 text-sm"
              :style="{ borderColor: C.border, color: C.textDim }"
              @click="handleClose"
            >
              取消
            </button>
            <button
              class="rounded-xl px-4 py-2 text-sm text-white transition-all hover:opacity-90 disabled:opacity-50"
              :style="{ background: C.text }"
              :disabled="!selectedCard"
              @click="handleConfirm"
            >
              继续创建
            </button>
          </div>
        </div>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.modal-enter-active,
.modal-leave-active {
  transition: opacity 0.2s ease;
}
.modal-enter-from,
.modal-leave-to {
  opacity: 0;
}
</style>
