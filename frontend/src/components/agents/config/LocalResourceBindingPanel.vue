<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import {
  ElButton,
  ElEmpty,
  ElInput,
  ElMessage,
  ElSkeleton,
  ElTag,
} from 'element-plus'
import type { AgentCardData } from '@/api/agentHubApi'
import {
  bindLocalResource,
  fetchLocalResourceCatalog,
  unbindLocalResource,
} from '@/api/localAgentConfigApi'
import type { LocalResourceCatalog, LocalResourceType } from '@/types/localAgentConfig'
import { useUserStore } from '@/stores/user'

const props = defineProps<{
  card: AgentCardData
  resourceType: LocalResourceType
  readonly?: boolean
}>()

const emit = defineEmits<{
  changed: []
}>()

const userStore = useUserStore()

const loading = ref(false)
const busy = ref(false)
const search = ref('')
const catalog = ref<LocalResourceCatalog | null>(null)

const filteredPool = computed(() => {
  const pool = catalog.value?.pool ?? []
  const q = search.value.trim().toLowerCase()
  if (!q) return pool
  return pool.filter(item =>
    item.name.toLowerCase().includes(q)
    || item.sourceLabel.toLowerCase().includes(q),
  )
})

async function loadCatalog() {
  if (!props.card) return
  loading.value = true
  try {
    catalog.value = await fetchLocalResourceCatalog(
      props.card.kind,
      props.card.id,
      props.resourceType,
      props.card.kind === 'avatar' ? userStore.requireUserCode() : undefined,
    )
  } catch (e) {
    catalog.value = null
    ElMessage.error(e instanceof Error ? e.message : '加载资源列表失败')
  } finally {
    loading.value = false
  }
}

async function handleBind(name: string, source: string) {
  if (props.readonly || busy.value) return
  busy.value = true
  try {
    await bindLocalResource({
      kind: props.card.kind,
      id: props.card.id,
      userCode: props.card.kind === 'avatar' ? userStore.requireUserCode() : undefined,
      resourceType: props.resourceType,
      name,
      source,
    })
    ElMessage.success(`已绑定 ${name}`)
    await loadCatalog()
    emit('changed')
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '绑定失败')
  } finally {
    busy.value = false
  }
}

async function handleUnbind(name: string) {
  if (props.readonly || busy.value) return
  busy.value = true
  try {
    await unbindLocalResource({
      kind: props.card.kind,
      id: props.card.id,
      userCode: props.card.kind === 'avatar' ? userStore.requireUserCode() : undefined,
      resourceType: props.resourceType,
      name,
    })
    ElMessage.success(`已解绑 ${name}`)
    await loadCatalog()
    emit('changed')
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '解绑失败')
  } finally {
    busy.value = false
  }
}

watch(
  () => [props.card?.id, props.card?.kind, props.resourceType] as const,
  () => {
    search.value = ''
    void loadCatalog()
  },
  { immediate: true },
)
</script>

<template>
  <div class="binding-panel">
    <ElSkeleton :loading="loading" animated :rows="4">
      <template #default>
        <div class="section-title">已绑定</div>
        <div v-if="catalog?.bound.length" class="bound-list">
          <div v-for="name in catalog.bound" :key="name" class="bound-row">
            <span class="bound-name">{{ name }}</span>
            <ElButton
              v-if="!readonly"
              size="small"
              text
              type="danger"
              :disabled="busy"
              @click="handleUnbind(name)"
            >
              解绑
            </ElButton>
          </div>
        </div>
        <ElEmpty v-else description="暂无绑定" :image-size="48" />

        <div class="section-title pool-title">资源池</div>
        <ElInput
          v-model="search"
          placeholder="搜索资源名称"
          clearable
          class="pool-search"
        />

        <div v-if="filteredPool.length" class="pool-list">
          <div v-for="item in filteredPool" :key="`${item.source}-${item.name}`" class="pool-row">
            <div class="pool-main">
              <span class="pool-name">{{ item.name }}</span>
              <ElTag size="small" effect="plain">{{ item.sourceLabel }}</ElTag>
            </div>
            <ElButton
              v-if="!readonly"
              size="small"
              type="primary"
              plain
              :disabled="busy"
              @click="handleBind(item.name, item.source)"
            >
              绑定
            </ElButton>
          </div>
        </div>
        <ElEmpty v-else description="暂无可绑定资源" :image-size="48" />
      </template>
    </ElSkeleton>
  </div>
</template>

<style scoped>
.binding-panel {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.section-title {
  font-size: 14px;
  font-weight: 600;
}

.pool-title {
  margin-top: 8px;
}

.bound-list,
.pool-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.bound-row,
.pool-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 12px;
  border: 1px solid var(--el-border-color-light);
  border-radius: 10px;
  background: var(--el-fill-color-blank);
}

.bound-name,
.pool-name {
  font-size: 13px;
  font-weight: 500;
}

.pool-main {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.pool-search {
  max-width: 320px;
}
</style>
