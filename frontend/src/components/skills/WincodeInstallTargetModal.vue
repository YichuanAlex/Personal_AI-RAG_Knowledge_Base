<script setup lang="ts">
import { ref, computed, watch } from 'vue'
import { AlertCircle, Bot, Check, Loader2, Minus, User, UserCircle, X } from 'lucide-vue-next'
import { ElMessage } from 'element-plus'
import { C } from '@/theme/colors'
import type { WincodeInstallTarget, WincodeSkillBindings, WincodeSkillItem } from '@/types/wincodeSkill'
import { fetchLocalList } from '@/api/agentHubApi'
import type { AgentCardData, LocalItem } from '@/api/agentHubApi'
import { fetchWincodeSkillBindings, installWincodeSkill } from '@/api/wincodeSkillApi'
import { useUserStore } from '@/stores/user'
import SearchBar from '@/components/shared/SearchBar.vue'

const props = defineProps<{
  show: boolean
  skill: WincodeSkillItem | null
}>()

const emit = defineEmits<{
  close: []
  installed: []
}>()

const userStore = useUserStore()

interface PickOption {
  id: string
  title: string
  subtitle: string
  bound: boolean
}

const selectUser = ref(false)
const selectedAgentIds = ref<Set<string>>(new Set())
const selectedAvatarIds = ref<Set<string>>(new Set())
const agentQuery = ref('')
const avatarQuery = ref('')
const loadingTargets = ref(false)
const loadingBindings = ref(false)
const installing = ref(false)
const bindings = ref<WincodeSkillBindings | null>(null)
const agents = ref<AgentCardData[]>([])
const avatars = ref<AgentCardData[]>([])

function toLocalAgentCard(item: LocalItem): AgentCardData {
  return {
    id: item.id,
    name: item.name,
    description: item.description || '',
    kind: item.kind,
    source: 'local',
    syncedFromCenter: item.syncedFromCenter,
    sourceHint: item.syncedFromCenter ? '中心同步' : '本地创建',
  }
}

const userId = computed(() => {
  userStore.init()
  return userStore.userId
})

const userCode = computed(() => {
  userStore.init()
  return userStore.userCode || '当前用户'
})

const userBound = computed(() =>
  bindings.value?.users.some(u => u.userCode === userCode.value) ?? false,
)

const avatarSectionLocked = computed(() => selectUser.value)
const userSectionLocked = computed(() => selectedAvatarIds.value.size > 0)

const agentOptions = computed<PickOption[]>(() => {
  const keyword = agentQuery.value.trim().toLowerCase()
  return agents.value
    .filter(item => !keyword || `${item.name}${item.code}${item.description}`.toLowerCase().includes(keyword))
    .map(item => {
      const id = item.id
      return {
        id,
        title: item.name,
        subtitle: item.code || item.description || id,
        bound: bindings.value?.appAgents.some(a => a.appAgentId === id || a.agentCode === id) ?? false,
      }
    })
})

const avatarOptions = computed<PickOption[]>(() => {
  const keyword = avatarQuery.value.trim().toLowerCase()
  return avatars.value
    .filter(item => !keyword || `${item.name}${item.code}${item.description}`.toLowerCase().includes(keyword))
    .map(item => {
      const id = item.id
      return {
        id,
        title: item.name,
        subtitle: item.code || item.description || id,
        bound: bindings.value?.avatars.some(a => a.avatarInstanceId === id || a.avatarCode === id) ?? false,
      }
    })
})

const selectedTargets = computed(() => {
  const rows: Array<{ type: 'USER' | 'APP_AGENT' | 'AVATAR'; id: string; label: string }> = []
  if (selectUser.value && !userBound.value) {
    rows.push({ type: 'USER', id: userCode.value, label: userCode.value })
  }
  for (const option of agentOptions.value) {
    if (selectedAgentIds.value.has(option.id) && !option.bound) {
      rows.push({ type: 'APP_AGENT', id: option.id, label: option.title })
    }
  }
  for (const option of avatarOptions.value) {
    if (selectedAvatarIds.value.has(option.id) && !option.bound) {
      rows.push({ type: 'AVATAR', id: option.id, label: option.title })
    }
  }
  return rows
})

const selectedCount = computed(() => selectedTargets.value.length)

const canConfirm = computed(() => selectedCount.value > 0 && !installing.value)

const boundCount = computed(() => {
  if (!bindings.value) return 0
  return bindings.value.users.length + bindings.value.avatars.length + bindings.value.appAgents.length
})

function resetSelection() {
  selectUser.value = false
  selectedAgentIds.value = new Set()
  selectedAvatarIds.value = new Set()
  agentQuery.value = ''
  avatarQuery.value = ''
}

watch(() => props.show, (visible) => {
  if (!visible) return
  resetSelection()
  bindings.value = null
  void loadModalData()
})

function toggleUser() {
  if (userBound.value || installing.value || userSectionLocked.value) return
  if (!selectUser.value) {
    selectedAvatarIds.value = new Set()
    selectUser.value = true
    return
  }
  selectUser.value = false
}

function toggleAgent(option: PickOption) {
  if (option.bound || installing.value) return
  const next = new Set(selectedAgentIds.value)
  if (next.has(option.id)) next.delete(option.id)
  else next.add(option.id)
  selectedAgentIds.value = next
}

function toggleAvatar(option: PickOption) {
  if (option.bound || installing.value || avatarSectionLocked.value) return
  selectUser.value = false
  const next = new Set(selectedAvatarIds.value)
  if (next.has(option.id)) next.delete(option.id)
  else next.add(option.id)
  selectedAvatarIds.value = next
}

function isAgentSelected(id: string) {
  return selectedAgentIds.value.has(id)
}

function isAvatarSelected(id: string) {
  return selectedAvatarIds.value.has(id)
}

async function loadModalData() {
  if (!props.skill) return
  loadingTargets.value = true
  loadingBindings.value = true
  try {
    userStore.init()
    const userCode = userStore.requireUserCode()
    const [localList, bindingReport] = await Promise.all([
      fetchLocalList(userCode),
      fetchWincodeSkillBindings({
        remoteUrl: props.skill.remoteUrl,
        repoId: props.skill.id,
        catalogCode: props.skill.code,
      }),
    ])
    agents.value = localList.filter(item => item.kind === 'agent').map(toLocalAgentCard)
    avatars.value = localList.filter(item => item.kind === 'avatar').map(toLocalAgentCard)
    bindings.value = bindingReport
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载绑定信息失败')
  } finally {
    loadingTargets.value = false
    loadingBindings.value = false
  }
}

async function confirmInstall() {
  if (!props.skill || !canConfirm.value) return
  installing.value = true
  try {
    const targets: WincodeInstallTarget[] = selectedTargets.value.map(row => ({
      type: row.type,
      id: row.id,
    }))
    const { result, message } = await installWincodeSkill({
      remoteUrl: props.skill.remoteUrl,
      defaultBranch: props.skill.defaultBranch,
      skillCode: props.skill.code,
      skillName: props.skill.name,
      description: props.skill.description,
      repoId: props.skill.id,
      targets,
    })
    const successCount = result.results.filter(r => r.success).length
    const total = result.results.length
    if (successCount === total) {
      ElMessage.success(message || `已成功安装到 ${successCount} 个载体`)
    } else if (successCount > 0) {
      ElMessage.warning(message || `部分成功（${successCount}/${total}）`)
    } else {
      const firstError = result.results.find(r => !r.success)?.message || '安装失败'
      throw new Error(firstError)
    }
    emit('installed')
    emit('close')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '安装失败')
  } finally {
    installing.value = false
  }
}
</script>

<template>
  <Teleport to="body">
    <div
      v-if="show && skill"
      class="fixed inset-0 z-50 flex items-center justify-center bg-black/30 p-4"
      @click.self="emit('close')"
    >
      <div
        class="flex max-h-[90vh] w-full max-w-2xl flex-col overflow-hidden rounded-2xl border shadow-xl"
        :style="{ background: C.panel, borderColor: C.border, boxShadow: C.shadow }"
        role="dialog"
        aria-modal="true"
        aria-labelledby="wincode-install-title"
      >
        <!-- Header -->
        <div
          class="flex items-start justify-between gap-3 border-b px-5 py-4"
          :style="{ borderColor: C.border, background: C.panelAlt }"
        >
          <div class="min-w-0">
            <p class="text-[11px] font-medium uppercase tracking-wide" :style="{ color: C.textFaint }">
              安装 WinCode 技能
            </p>
            <h3 id="wincode-install-title" class="mt-1 truncate text-[16px] font-semibold" :style="{ color: C.text }">
              {{ skill.name }}
            </h3>
            <p class="mt-0.5 truncate text-[12px]" :style="{ color: C.textMute }">{{ skill.code }}</p>
          </div>
          <button
            type="button"
            class="cursor-pointer rounded-lg p-1.5 transition-colors duration-200 hover:bg-black/5"
            aria-label="关闭"
            @click="emit('close')"
          >
            <X :size="18" :color="C.textMute" />
          </button>
        </div>

        <!-- Mutex hint -->
        <div
          class="mx-5 mt-4 flex items-start gap-2 rounded-xl border px-3 py-2.5"
          :style="{ borderColor: C.border, background: C.amberSoft }"
        >
          <AlertCircle :size="14" class="mt-0.5 shrink-0" :color="C.amber" />
          <p class="text-[11px] leading-relaxed" :style="{ color: C.textDim }">
            可多选智能体与分身；<strong :style="{ color: C.text }">用户与分身互斥</strong>。安装仅写入本地 dgspace，不写库、不同步 Git。
          </p>
        </div>

        <!-- Scrollable sections -->
        <div
          v-loading="loadingTargets || loadingBindings"
          class="min-h-0 flex-1 overflow-y-auto px-5 py-4 space-y-4"
          style="scrollbar-width: thin"
        >
          <!-- User -->
          <section>
            <div class="mb-2 flex items-center gap-2">
              <User :size="14" :color="C.accentStrong" />
              <span class="text-[12px] font-semibold" :style="{ color: C.text }">用户</span>
              <span v-if="userSectionLocked" class="text-[10px]" :style="{ color: C.textMute }">已选分身，不可选用户</span>
            </div>
            <button
              type="button"
              class="flex w-full cursor-pointer items-center gap-3 rounded-xl border px-3 py-2.5 text-left transition-colors duration-200"
              :class="{ 'pointer-events-none': userSectionLocked || userBound }"
              :style="{
                borderColor: selectUser ? C.accent : C.border,
                background: selectUser ? C.accentSoft : C.panel,
                opacity: userSectionLocked && !userBound ? 0.45 : userBound ? 0.72 : 1,
              }"
              :disabled="userBound || installing"
              @click="toggleUser"
            >
              <div
                class="flex h-5 w-5 shrink-0 items-center justify-center rounded border transition-colors duration-200"
                :style="{
                  borderColor: selectUser ? C.accent : C.borderStrong,
                  background: selectUser ? C.accent : C.panel,
                }"
              >
                <Check v-if="selectUser" :size="12" :color="C.onDark" />
              </div>
              <div class="min-w-0 flex-1">
                <div class="flex items-center gap-2">
                  <span class="text-[13px] font-medium" :style="{ color: C.text }">{{ userCode }}</span>
                  <span
                    v-if="userBound"
                    class="rounded-md px-1.5 py-0.5 text-[10px] font-medium"
                    :style="{ background: C.panelAlt, color: C.textDim }"
                  >
                    已绑定
                  </span>
                </div>
                <p class="text-[11px]" :style="{ color: C.textMute }">个人技能库 · {{ userId }}</p>
              </div>
            </button>
          </section>

          <!-- Agents -->
          <section>
            <div class="mb-2 flex items-center justify-between gap-2">
              <div class="flex items-center gap-2">
                <Bot :size="14" :color="C.blue" />
                <span class="text-[12px] font-semibold" :style="{ color: C.text }">智能体</span>
                <span class="text-[10px]" :style="{ color: C.textFaint }">可多选</span>
              </div>
            </div>
            <div class="mb-2">
              <SearchBar v-model="agentQuery" placeholder="搜索智能体" />
            </div>
            <div
              class="max-h-[168px] space-y-1.5 overflow-y-auto rounded-xl border p-2"
              :style="{ borderColor: C.border, background: C.mainBg }"
            >
              <div
                v-if="agentOptions.length === 0"
                class="flex h-24 items-center justify-center text-[12px]"
                :style="{ color: C.textMute }"
              >
                暂无可用智能体
              </div>
              <button
                v-for="option in agentOptions"
                :key="option.id"
                type="button"
                class="flex w-full cursor-pointer items-center gap-3 rounded-lg border px-3 py-2 text-left transition-colors duration-200"
                :style="{
                  borderColor: isAgentSelected(option.id) ? C.accent : 'transparent',
                  background: isAgentSelected(option.id) ? C.accentSoft : C.panel,
                  opacity: option.bound ? 0.72 : 1,
                }"
                :disabled="option.bound || installing"
                @click="toggleAgent(option)"
              >
                <div
                  class="flex h-5 w-5 shrink-0 items-center justify-center rounded border"
                  :style="{
                    borderColor: isAgentSelected(option.id) ? C.accent : C.borderStrong,
                    background: isAgentSelected(option.id) ? C.accent : C.panel,
                  }"
                >
                  <Check v-if="isAgentSelected(option.id)" :size="12" :color="C.onDark" />
                  <Minus v-else-if="option.bound" :size="10" :color="C.textFaint" />
                </div>
                <div class="min-w-0 flex-1">
                  <div class="flex items-center gap-2">
                    <span class="truncate text-[12px] font-medium" :style="{ color: C.text }">{{ option.title }}</span>
                    <span
                      v-if="option.bound"
                      class="shrink-0 rounded px-1 py-0.5 text-[10px]"
                      :style="{ background: C.panelAlt, color: C.textDim }"
                    >
                      已绑定
                    </span>
                  </div>
                  <p class="truncate text-[10px]" :style="{ color: C.textMute }">{{ option.subtitle }}</p>
                </div>
              </button>
            </div>
          </section>

          <!-- Avatars -->
          <section>
            <div class="mb-2 flex items-center gap-2">
              <UserCircle :size="14" :color="C.olive" />
              <span class="text-[12px] font-semibold" :style="{ color: C.text }">分身</span>
              <span class="text-[10px]" :style="{ color: C.textFaint }">可多选</span>
              <span v-if="avatarSectionLocked" class="text-[10px]" :style="{ color: C.textMute }">已选用户，不可选分身</span>
            </div>
            <div
              class="mb-2"
              :class="{ 'pointer-events-none opacity-45': avatarSectionLocked }"
            >
              <SearchBar v-model="avatarQuery" placeholder="搜索分身" />
            </div>
            <div
              class="max-h-[168px] space-y-1.5 overflow-y-auto rounded-xl border p-2 transition-opacity duration-200"
              :style="{ borderColor: C.border, background: C.mainBg, opacity: avatarSectionLocked ? 0.45 : 1 }"
              :class="{ 'pointer-events-none': avatarSectionLocked }"
            >
              <div
                v-if="avatarOptions.length === 0"
                class="flex h-24 items-center justify-center text-[12px]"
                :style="{ color: C.textMute }"
              >
                暂无可用分身
              </div>
              <button
                v-for="option in avatarOptions"
                :key="option.id"
                type="button"
                class="flex w-full cursor-pointer items-center gap-3 rounded-lg border px-3 py-2 text-left transition-colors duration-200"
                :style="{
                  borderColor: isAvatarSelected(option.id) ? C.accent : 'transparent',
                  background: isAvatarSelected(option.id) ? C.accentSoft : C.panel,
                  opacity: option.bound ? 0.72 : 1,
                }"
                :disabled="option.bound || installing || avatarSectionLocked"
                @click="toggleAvatar(option)"
              >
                <div
                  class="flex h-5 w-5 shrink-0 items-center justify-center rounded border"
                  :style="{
                    borderColor: isAvatarSelected(option.id) ? C.accent : C.borderStrong,
                    background: isAvatarSelected(option.id) ? C.accent : C.panel,
                  }"
                >
                  <Check v-if="isAvatarSelected(option.id)" :size="12" :color="C.onDark" />
                  <Minus v-else-if="option.bound" :size="10" :color="C.textFaint" />
                </div>
                <div class="min-w-0 flex-1">
                  <div class="flex items-center gap-2">
                    <span class="truncate text-[12px] font-medium" :style="{ color: C.text }">{{ option.title }}</span>
                    <span
                      v-if="option.bound"
                      class="shrink-0 rounded px-1 py-0.5 text-[10px]"
                      :style="{ background: C.panelAlt, color: C.textDim }"
                    >
                      已绑定
                    </span>
                  </div>
                  <p class="truncate text-[10px]" :style="{ color: C.textMute }">{{ option.subtitle }}</p>
                </div>
              </button>
            </div>
          </section>

          <p v-if="boundCount > 0" class="text-[11px]" :style="{ color: C.textFaint }">
            该技能已在 {{ boundCount }} 个载体上绑定
          </p>
        </div>

        <!-- Footer -->
        <div
          class="border-t px-5 py-4"
          :style="{ borderColor: C.border, background: C.panelAlt }"
        >
          <div v-if="selectedCount > 0" class="mb-3 flex flex-wrap gap-1.5">
            <span
              v-for="(item, index) in selectedTargets"
              :key="`${item.type}-${item.id}-${index}`"
              class="inline-flex items-center rounded-full px-2 py-0.5 text-[10px] font-medium"
              :style="{ background: C.accentSoft, color: C.accentStrong }"
            >
              {{ item.type === 'USER' ? '用户' : item.type === 'APP_AGENT' ? '智能体' : '分身' }} · {{ item.label }}
            </span>
          </div>
          <div class="flex items-center justify-between gap-3">
            <span class="text-[12px]" :style="{ color: C.textDim }">
              已选 <strong :style="{ color: C.text }">{{ selectedCount }}</strong> 项
            </span>
            <div class="flex gap-2">
              <button
                type="button"
                class="cursor-pointer rounded-xl border px-4 py-2 text-[13px] font-medium transition-colors duration-200 hover:bg-black/5"
                :style="{ borderColor: C.border, color: C.textDim }"
                :disabled="installing"
                @click="emit('close')"
              >
                取消
              </button>
              <button
                type="button"
                class="inline-flex cursor-pointer items-center gap-2 rounded-xl px-4 py-2 text-[13px] font-medium transition-opacity duration-200 hover:opacity-90 disabled:cursor-not-allowed disabled:opacity-50"
                :style="{ background: C.text, color: C.onDark }"
                :disabled="!canConfirm"
                @click="confirmInstall"
              >
                <Loader2 v-if="installing" :size="14" class="animate-spin" />
                {{ installing ? '安装中…' : `确认安装${selectedCount > 0 ? ` (${selectedCount})` : ''}` }}
              </button>
            </div>
          </div>
        </div>
      </div>
    </div>
  </Teleport>
</template>

<style scoped></style>
