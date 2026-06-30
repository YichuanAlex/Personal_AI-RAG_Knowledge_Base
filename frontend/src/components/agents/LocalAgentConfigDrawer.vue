<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import {
  ElAlert,
  ElButton,
  ElDescriptions,
  ElDescriptionsItem,
  ElDrawer,
  ElForm,
  ElFormItem,
  ElInput,
  ElMessage,
  ElOption,
  ElRadio,
  ElRadioGroup,
  ElSelect,
  ElSkeleton,
  ElTabPane,
  ElTabs,
  ElTag,
} from 'element-plus'
import type { FormInstance, FormRules } from 'element-plus'
import type { AgentCardData } from '@/api/agentHubApi'
import { fetchLocalAgentConfig, saveLocalAgentConfig, uploadLocalAgentAvatar } from '@/api/localAgentConfigApi'
import type { LocalAgentConfigDetail } from '@/types/localAgentConfig'
import LocalConfigModeSwitch from './config/LocalConfigModeSwitch.vue'
import LocalMdAdvancedPanel from './config/LocalMdAdvancedPanel.vue'
import LocalResourceBindingPanel from './config/LocalResourceBindingPanel.vue'
import LocalStringListField from './config/LocalStringListField.vue'
import AvatarImageUpload from './config/AvatarImageUpload.vue'
import type { AvatarParsedConfig } from '@/utils/avatarConfigMarkdown'
import { parseConfigFiles } from '@/utils/avatarConfigMarkdown'
import {
  type AgentBasicForm,
  type AvatarConfigForm,
  type ConfigTabKey,
  type FrontmatterEnvelope,
  bindingTotal,
  buildLocalAgentSaveFiles,
  buildLocalAvatarSaveFiles,
  flushAvatarFormToVirtualFiles,
  frontmatterToAgentBasicForm,
  parseLocalAvatar,
  splitFrontmatterEnvelope,
  syncAvatarFormFromParsed,
} from '@/utils/localAgentConfigAdapter'
import { useUserStore } from '@/stores/user'

const props = defineProps<{
  show: boolean
  card: AgentCardData | null
}>()

const emit = defineEmits<{
  close: []
  saved: []
}>()

const userStore = useUserStore()

const loading = ref(false)
const saving = ref(false)
const avatarUploading = ref(false)
const error = ref<string | null>(null)
const detail = ref<LocalAgentConfigDetail | null>(null)
const activeTab = ref('overview')
const dirty = ref(false)

const envelope = ref<FrontmatterEnvelope>({ format: 'none', raw: '', data: {}, body: '' })
const parsedConfig = ref<AvatarParsedConfig | null>(null)
const draftFiles = reactive<Record<string, string>>({})
const virtualDraft = reactive<Record<'identity.md' | 'user.md' | 'soul.md' | 'agents.md', string>>({
  'identity.md': '',
  'user.md': '',
  'soul.md': '',
  'agents.md': '',
})

const tabMode = reactive<Record<ConfigTabKey, 'normal' | 'advanced'>>({
  identity: 'normal',
  userProfile: 'normal',
  soul: 'normal',
  behavior: 'normal',
})

const agentBasic = reactive<AgentBasicForm>({
  displayName: '',
  description: '',
  mode: 'primary',
  version: '',
  welcomeMessage: '',
  promptBody: '',
  tools: { allow: ['*'], deny: [], ask: [] },
  skills: { allow: ['*'], deny: [], ask: [] },
  mcp: { allow: ['*'], deny: [], ask: [] },
  a2ui: { allow: ['*'], deny: [], ask: [] },
})

const avatarForm = reactive<AvatarConfigForm>({
  instanceName: '',
  avatarCode: '',
  displayName: '',
  description: '',
  workIdentity: '',
  responsibilities: '',
  modelId: '',
  maxTokens: '',
  defaultPermission: 'ask',
  representative: '',
  userPreferences: '',
  focusProjects: '',
  dislikes: '',
  personality: '',
  boundaries: '',
  skillOrchestration: '',
  mcpData: '',
  workPrinciples: [],
  answerBoundaries: [],
  forbiddenBehaviors: [],
})

const advancedFileKey = ref('agent.md')
const identityFormRef = ref<FormInstance>()

const isAvatar = computed(() => props.card?.kind === 'avatar')
const readOnly = computed(() => detail.value?.readOnly ?? false)
const drawerTitle = computed(() =>
  (isAvatar.value ? avatarForm.instanceName : agentBasic.displayName)
  || props.card?.name
  || '配置',
)

const avatarPreviewUrl = computed(() => detail.value?.avatarUrl || '')
const avatarInitial = computed(() =>
  avatarForm.instanceName || avatarForm.displayName || props.card?.name || detail.value?.id || 'A',
)

const identityRules: FormRules = {
  instanceName: [{ required: true, message: '请输入分身名称', trigger: 'blur' }],
}

const agentModeOptions = [
  { value: 'primary', label: 'primary — 主智能体（会话下拉可见）' },
  { value: 'coordinator', label: 'coordinator — 群组主持' },
  { value: 'subagent', label: 'subagent — 子智能体' },
] as const

const advancedFileOptions = computed(() =>
  Object.keys(draftFiles).map(key => ({ key, label: key })),
)

const capabilityItems = computed(() => {
  const bindings = detail.value?.bindings
  if (!bindings) return []
  return [
    { label: '技能', count: bindings.skills.length, names: bindings.skills },
    { label: '工具', count: bindings.tools.length, names: bindings.tools },
    { label: 'MCP', count: bindings.mcp.length, names: bindings.mcp },
    { label: 'A2UI', count: bindings.a2ui.length, names: bindings.a2ui },
  ]
})

function markDirty() {
  dirty.value = true
}

function resetAgentDraft(data: LocalAgentConfigDetail) {
  envelope.value = splitFrontmatterEnvelope(data.configFiles['agent.md'] || '')
  Object.assign(agentBasic, frontmatterToAgentBasicForm(envelope.value))
  advancedFileKey.value = 'agent.md'
}

function resetAvatarDraft(data: LocalAgentConfigDetail, seedName: string) {
  const parsedBundle = parseLocalAvatar(data.configFiles, seedName)
  envelope.value = parsedBundle.envelope
  parsedConfig.value = parsedBundle.parsed
  Object.assign(agentBasic, frontmatterToAgentBasicForm(parsedBundle.envelope))
  virtualDraft['identity.md'] = parsedBundle.virtualFiles['identity.md']
  virtualDraft['user.md'] = parsedBundle.virtualFiles['user.md']
  virtualDraft['soul.md'] = parsedBundle.virtualFiles['soul.md']
  virtualDraft['agents.md'] = parsedBundle.virtualFiles['agents.md']
  Object.assign(avatarForm, syncAvatarFormFromParsed(parsedBundle.parsed, parsedBundle.envelope))
  tabMode.identity = 'normal'
  tabMode.userProfile = 'normal'
  tabMode.soul = 'normal'
  tabMode.behavior = 'normal'
  advancedFileKey.value = 'agent.md'
}

function resetDraft(data: LocalAgentConfigDetail) {
  for (const key of Object.keys(draftFiles)) {
    delete draftFiles[key]
  }
  for (const [key, value] of Object.entries(data.configFiles)) {
    draftFiles[key] = value
  }
  if (isAvatar.value) {
    resetAvatarDraft(data, props.card?.name || data.id)
  } else {
    resetAgentDraft(data)
  }
  dirty.value = false
}

function handleAvatarModeChange(tab: ConfigTabKey, mode: 'normal' | 'advanced') {
  if (tabMode[tab] === mode) return
  if (mode === 'advanced') {
    if (parsedConfig.value) {
      flushAvatarFormToVirtualFiles(avatarForm, parsedConfig.value, tabMode, virtualDraft)
    }
    tabMode[tab] = 'advanced'
    markDirty()
    return
  }
  if (parsedConfig.value) {
    const reparsed = parseConfigFiles(virtualDraft, parsedConfig.value)
    parsedConfig.value = reparsed
    Object.assign(avatarForm, syncAvatarFormFromParsed(reparsed, envelope.value))
  }
  tabMode[tab] = 'normal'
}

function buildSavePayload(): Record<string, string> {
  const built = isAvatar.value && parsedConfig.value
    ? buildLocalAvatarSaveFiles(
        avatarForm,
        parsedConfig.value,
        envelope.value,
        tabMode,
        virtualDraft,
      )
    : buildLocalAgentSaveFiles(agentBasic, envelope.value)

  const merged = { ...built }
  for (const [key, value] of Object.entries(draftFiles)) {
    if (value != null && value !== built[key]) {
      merged[key] = value
    }
  }
  return merged
}

async function loadDetail() {
  if (!props.card) return
  loading.value = true
  error.value = null
  detail.value = null
  activeTab.value = 'overview'
  try {
    const data = await fetchLocalAgentConfig(
      props.card.kind,
      props.card.id,
      props.card.kind === 'avatar' ? userStore.requireUserCode() : undefined,
    )
    detail.value = data
    resetDraft(data)
  } catch (e) {
    error.value = e instanceof Error ? e.message : '加载配置失败'
  } finally {
    loading.value = false
  }
}

async function saveAllConfig() {
  if (!props.card || readOnly.value) return
  if (isAvatar.value && identityFormRef.value) {
    const valid = await identityFormRef.value.validate().catch(() => false)
    if (!valid) return
  }
  saving.value = true
  try {
    await saveLocalAgentConfig({
      kind: props.card.kind,
      id: props.card.id,
      userCode: props.card.kind === 'avatar' ? userStore.requireUserCode() : undefined,
      configFiles: buildSavePayload(),
    })
    dirty.value = false
    ElMessage.success('配置已保存到物料库')
    emit('saved')
    await loadDetail()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '保存失败')
  } finally {
    saving.value = false
  }
}

async function handleAvatarUpload(file: File) {
  if (!props.card || readOnly.value) return
  avatarUploading.value = true
  try {
    const result = await uploadLocalAgentAvatar(
      props.card.kind,
      props.card.id,
      file,
      props.card.kind === 'avatar' ? userStore.requireUserCode() : undefined,
    )
    if (detail.value) {
      detail.value = {
        ...detail.value,
        avatarUrl: result.avatarUrl,
        appearancePath: result.appearancePath,
      }
    }
    ElMessage.success('头像已上传')
    emit('saved')
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '上传头像失败')
  } finally {
    avatarUploading.value = false
  }
}

async function handleBindingsChanged() {
  await loadDetail()
  emit('saved')
}

watch(
  () => [props.show, props.card?.id, props.card?.kind] as const,
  ([visible]) => {
    if (visible) void loadDetail()
    else {
      detail.value = null
      error.value = null
      dirty.value = false
    }
  },
)
</script>

<template>
  <ElDrawer
    :model-value="show"
    :show-close="false"
    size="960px"
    class="local-agent-config-drawer"
    @close="emit('close')"
  >
    <template #header>
      <div class="drawer-head">
        <div>
          <div class="drawer-title">{{ drawerTitle }}</div>
          <div v-if="detail" class="drawer-meta">
            <ElTag size="small" effect="plain">{{ isAvatar ? '分身' : '智能体' }}</ElTag>
            <span>{{ detail.id }}</span>
            <ElTag v-if="readOnly" size="small" type="warning">只读</ElTag>
          </div>
        </div>
        <div class="drawer-actions">
          <ElButton v-if="detail && !readOnly" type="primary" :loading="saving" @click="saveAllConfig">
            保存配置
            <span v-if="dirty" class="save-dot" />
          </ElButton>
          <ElButton @click="emit('close')">关闭</ElButton>
        </div>
      </div>
    </template>

    <ElSkeleton :loading="loading" animated :rows="8">
      <template #default>
        <ElAlert v-if="error" type="error" :closable="false" :title="error" class="mb-4" />

        <ElTabs v-else-if="detail" v-model="activeTab" class="config-tabs">
          <ElTabPane label="概览" name="overview">
            <div class="panel-stack">
              <ElDescriptions :column="3" border>
                <ElDescriptionsItem label="类型">{{ isAvatar ? '数字分身' : '智能体' }}</ElDescriptionsItem>
                <ElDescriptionsItem label="能力资源">{{ bindingTotal(detail.bindings) }} 项</ElDescriptionsItem>
                <ElDescriptionsItem label="运行模式">{{ agentBasic.mode || detail.parsed.mode || '—' }}</ElDescriptionsItem>
                <ElDescriptionsItem label="显示名称">{{ isAvatar ? avatarForm.displayName : agentBasic.displayName || '—' }}</ElDescriptionsItem>
                <ElDescriptionsItem label="目录 ID">{{ detail.id }}</ElDescriptionsItem>
                <ElDescriptionsItem v-if="detail.parsed.instanceId" label="实例 ID">{{ detail.parsed.instanceId }}</ElDescriptionsItem>
              </ElDescriptions>

              <div class="section-title">能力摘要</div>
              <div class="cap-grid">
                <div v-for="item in capabilityItems" :key="item.label" class="cap-card">
                  <div class="cap-label">{{ item.label }}</div>
                  <div class="cap-count">{{ item.count }}</div>
                  <div class="cap-names">{{ item.names.length ? item.names.slice(0, 8).join('、') : '暂无绑定' }}</div>
                </div>
              </div>
            </div>
          </ElTabPane>

          <ElTabPane v-if="!isAvatar" label="基础配置" name="basic">
            <ElForm label-width="96px" :disabled="readOnly" @input="markDirty">
              <div class="section-title">基础信息</div>
              <ElFormItem label="显示名称">
                <ElInput v-model="agentBasic.displayName" @input="markDirty" />
              </ElFormItem>
              <ElFormItem label="描述">
                <ElInput v-model="agentBasic.description" type="textarea" :rows="3" @input="markDirty" />
              </ElFormItem>
              <div class="form-grid">
                <ElFormItem label="运行模式">
                  <ElSelect v-model="agentBasic.mode" style="width: 100%" @change="markDirty">
                    <ElOption
                      v-for="opt in agentModeOptions"
                      :key="opt.value"
                      :label="opt.label"
                      :value="opt.value"
                    />
                  </ElSelect>
                </ElFormItem>
                <ElFormItem label="版本号">
                  <ElInput v-model="agentBasic.version" @input="markDirty" />
                </ElFormItem>
              </div>
              <ElFormItem label="欢迎语">
                <ElInput v-model="agentBasic.welcomeMessage" type="textarea" :rows="2" @input="markDirty" />
              </ElFormItem>
              <div class="section-title">系统提示词</div>
              <ElFormItem label="正文">
                <ElInput v-model="agentBasic.promptBody" type="textarea" :rows="14" @input="markDirty" />
              </ElFormItem>
            </ElForm>
          </ElTabPane>

          <ElTabPane v-if="isAvatar" label="身份设定" name="identity">
            <LocalConfigModeSwitch
              :mode="tabMode.identity"
              advanced-label="agent.md 正文"
              @update:mode="handleAvatarModeChange('identity', $event)"
            />
            <LocalMdAdvancedPanel
              v-if="tabMode.identity === 'advanced'"
              v-model="virtualDraft['identity.md']"
              source-label="agent.md 正文"
              :readonly="readOnly"
              @update:model-value="markDirty"
            />
            <ElForm
              v-else
              ref="identityFormRef"
              :model="avatarForm"
              :rules="identityRules"
              label-width="96px"
              :disabled="readOnly"
            >
              <AvatarImageUpload
                :avatar-url="avatarPreviewUrl"
                :initial="avatarInitial"
                :readonly="readOnly"
                :uploading="avatarUploading"
                @upload="handleAvatarUpload"
              />
              <div class="section-title">agent.md 正文</div>
              <div class="form-grid">
                <ElFormItem label="分身名称" prop="instanceName">
                  <ElInput v-model="avatarForm.instanceName" @input="markDirty" />
                </ElFormItem>
                <ElFormItem label="工作身份">
                  <ElInput v-model="avatarForm.workIdentity" @input="markDirty" />
                </ElFormItem>
              </div>
              <ElFormItem label="职责">
                <ElInput v-model="avatarForm.responsibilities" type="textarea" :rows="5" @input="markDirty" />
              </ElFormItem>
              <div class="section-title">元数据</div>
              <div class="form-grid">
                <ElFormItem label="目录编码">
                  <ElInput v-model="avatarForm.avatarCode" disabled />
                </ElFormItem>
                <ElFormItem label="模型 ID">
                  <ElInput v-model="avatarForm.modelId" @input="markDirty" />
                </ElFormItem>
                <ElFormItem label="步数">
                  <ElInput v-model="avatarForm.maxTokens" @input="markDirty" />
                </ElFormItem>
              </div>
              <ElFormItem label="描述">
                <ElInput v-model="avatarForm.description" type="textarea" :rows="3" @input="markDirty" />
              </ElFormItem>
              <ElFormItem label="默认权限">
                <ElRadioGroup v-model="avatarForm.defaultPermission" @change="markDirty">
                  <ElRadio label="allow">允许</ElRadio>
                  <ElRadio label="ask">询问</ElRadio>
                  <ElRadio label="deny">拒绝</ElRadio>
                </ElRadioGroup>
              </ElFormItem>
            </ElForm>
          </ElTabPane>

          <ElTabPane v-if="isAvatar" label="用户画像" name="userProfile">
            <LocalConfigModeSwitch
              :mode="tabMode.userProfile"
              advanced-label="person/user.md"
              @update:mode="handleAvatarModeChange('userProfile', $event)"
            />
            <LocalMdAdvancedPanel
              v-if="tabMode.userProfile === 'advanced'"
              v-model="virtualDraft['user.md']"
              source-label="person/user.md"
              :readonly="readOnly"
              @update:model-value="markDirty"
            />
            <ElForm v-else label-width="120px" :disabled="readOnly">
              <ElFormItem label="代表用户">
                <ElInput v-model="avatarForm.representative" @input="markDirty" />
              </ElFormItem>
              <ElFormItem label="用户偏好">
                <ElInput v-model="avatarForm.userPreferences" type="textarea" :rows="4" @input="markDirty" />
              </ElFormItem>
              <ElFormItem label="关注项目">
                <ElInput v-model="avatarForm.focusProjects" type="textarea" :rows="4" @input="markDirty" />
              </ElFormItem>
              <ElFormItem label="禁忌/不喜欢">
                <ElInput v-model="avatarForm.dislikes" type="textarea" :rows="4" @input="markDirty" />
              </ElFormItem>
            </ElForm>
          </ElTabPane>

          <ElTabPane v-if="isAvatar" label="人格表达" name="soul">
            <LocalConfigModeSwitch
              :mode="tabMode.soul"
              advanced-label="person/soul.md"
              @update:mode="handleAvatarModeChange('soul', $event)"
            />
            <LocalMdAdvancedPanel
              v-if="tabMode.soul === 'advanced'"
              v-model="virtualDraft['soul.md']"
              source-label="person/soul.md"
              :readonly="readOnly"
              @update:model-value="markDirty"
            />
            <ElForm v-else label-width="96px" :disabled="readOnly">
              <ElFormItem label="人格">
                <ElInput v-model="avatarForm.personality" type="textarea" :rows="6" @input="markDirty" />
              </ElFormItem>
              <ElFormItem label="边界">
                <ElInput v-model="avatarForm.boundaries" type="textarea" :rows="6" @input="markDirty" />
              </ElFormItem>
            </ElForm>
          </ElTabPane>

          <ElTabPane v-if="isAvatar" label="行为准则" name="behavior">
            <LocalConfigModeSwitch
              :mode="tabMode.behavior"
              advanced-label="person/rules.md"
              @update:mode="handleAvatarModeChange('behavior', $event)"
            />
            <LocalMdAdvancedPanel
              v-if="tabMode.behavior === 'advanced'"
              v-model="virtualDraft['agents.md']"
              source-label="person/rules.md"
              :readonly="readOnly"
              @update:model-value="markDirty"
            />
            <ElForm v-else label-width="96px" :disabled="readOnly">
              <ElFormItem label="技能编排">
                <ElInput v-model="avatarForm.skillOrchestration" type="textarea" :rows="6" @input="markDirty" />
              </ElFormItem>
              <ElFormItem label="MCP 与数据">
                <ElInput v-model="avatarForm.mcpData" type="textarea" :rows="4" @input="markDirty" />
              </ElFormItem>
              <ElFormItem label="工作原则">
                <LocalStringListField v-model="avatarForm.workPrinciples" @update:model-value="markDirty" />
              </ElFormItem>
              <ElFormItem label="回答边界">
                <LocalStringListField v-model="avatarForm.answerBoundaries" @update:model-value="markDirty" />
              </ElFormItem>
              <ElFormItem label="禁止行为">
                <LocalStringListField v-model="avatarForm.forbiddenBehaviors" @update:model-value="markDirty" />
              </ElFormItem>
            </ElForm>
          </ElTabPane>

          <ElTabPane label="Skills" name="skills" lazy>
            <LocalResourceBindingPanel
              v-if="card"
              :card="card"
              resource-type="skills"
              :readonly="readOnly"
              @changed="handleBindingsChanged"
            />
          </ElTabPane>

          <ElTabPane label="Tools" name="tools" lazy>
            <LocalResourceBindingPanel
              v-if="card"
              :card="card"
              resource-type="tools"
              :readonly="readOnly"
              @changed="handleBindingsChanged"
            />
          </ElTabPane>

          <ElTabPane label="MCP" name="mcp" lazy>
            <LocalResourceBindingPanel
              v-if="card"
              :card="card"
              resource-type="mcp"
              :readonly="readOnly"
              @changed="handleBindingsChanged"
            />
          </ElTabPane>

          <ElTabPane label="A2UI" name="a2ui" lazy>
            <LocalResourceBindingPanel
              v-if="card"
              :card="card"
              resource-type="a2ui"
              :readonly="readOnly"
              @changed="handleBindingsChanged"
            />
          </ElTabPane>

          <ElTabPane label="高级文本" name="advanced">
            <ElFormItem label="配置文件">
              <ElSelect v-model="advancedFileKey" style="width: 100%">
                <ElOption
                  v-for="item in advancedFileOptions"
                  :key="item.key"
                  :label="item.label"
                  :value="item.key"
                />
              </ElSelect>
            </ElFormItem>
            <ElInput
              v-if="draftFiles[advancedFileKey] != null"
              v-model="draftFiles[advancedFileKey]"
              type="textarea"
              :rows="22"
              :readonly="readOnly"
              @input="markDirty"
            />
          </ElTabPane>
        </ElTabs>
      </template>
    </ElSkeleton>
  </ElDrawer>
</template>

<style scoped>
.drawer-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
}

.drawer-title {
  font-size: 18px;
  font-weight: 600;
}

.drawer-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 8px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.drawer-actions {
  display: flex;
  gap: 8px;
}

.save-dot {
  display: inline-block;
  width: 7px;
  height: 7px;
  margin-left: 6px;
  border-radius: 999px;
  background: #ef4444;
}

.panel-stack,
.config-tabs :deep(.el-tab-pane) {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.section-title {
  margin-top: 8px;
  font-size: 14px;
  font-weight: 600;
}

.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 16px;
}

.cap-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
}

.cap-card {
  padding: 12px;
  border: 1px solid var(--el-border-color-light);
  border-radius: 10px;
  background: var(--el-fill-color-blank);
}

.cap-label {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.cap-count {
  margin-top: 4px;
  font-size: 20px;
  font-weight: 600;
}

.cap-names {
  margin-top: 6px;
  font-size: 11px;
  line-height: 1.5;
  color: var(--el-text-color-secondary);
}

.binding-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

.empty-hint {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.mb-3 { margin-bottom: 12px; }
.mb-4 { margin-bottom: 16px; }
.mr-1 { margin-right: 4px; }
.mb-1 { margin-bottom: 4px; }

@media (max-width: 900px) {
  .cap-grid,
  .form-grid {
    grid-template-columns: 1fr;
  }
}
</style>

<style>
.local-agent-config-drawer .el-drawer__header {
  margin-bottom: 0;
  padding-bottom: 12px;
  border-bottom: 1px solid var(--el-border-color-light);
}
</style>
