<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { Bot, User, Trash2, Settings, Sparkles, Wrench, Plug, LayoutTemplate } from 'lucide-vue-next'
import { C } from '@/theme/colors'

const props = withDefaults(
  defineProps<{
    name: string
    desc: string
    code?: string
    iconUrl?: string
    kind: 'agent' | 'avatar'
    kindLabel?: string
    versionNo?: string
    recentActivity?: string
    sourceHint?: string
    templateName?: string
    modelId?: string
    skillCount?: number
    toolCount?: number
    mcpCount?: number
    a2uiCount?: number
    skillNames?: string[]
    toolNames?: string[]
    mcpNames?: string[]
    a2uiNames?: string[]
    source?: 'center' | 'local'
    synced?: boolean
    syncedFromCenter?: boolean
    syncable?: boolean
    syncing?: boolean
  }>(),
  {
    code: '',
    iconUrl: '',
    kindLabel: '',
    versionNo: '',
    recentActivity: '',
    sourceHint: '',
    templateName: '',
    modelId: '',
    skillCount: 0,
    toolCount: 0,
    mcpCount: 0,
    a2uiCount: 0,
    skillNames: () => [],
    toolNames: () => [],
    mcpNames: () => [],
    a2uiNames: () => [],
    source: 'center',
    synced: false,
    syncedFromCenter: false,
    syncable: false,
    syncing: false,
  },
)

const emit = defineEmits<{
  summon: []
  use: []
  delete: []
  config: []
}>()

const iconComponent = computed(() => (props.kind === 'agent' ? Bot : User))
const iconLoadFailed = ref(false)

watch(
  () => props.iconUrl,
  () => {
    iconLoadFailed.value = false
  },
)

const showIconImage = computed(() => Boolean(props.iconUrl) && !iconLoadFailed.value)
const resolvedKindLabel = computed(
  () => props.kindLabel || (props.kind === 'agent' ? '智能体' : '分身'),
)

const contextLine = computed(() => {
  if (props.kind === 'avatar') {
    const parts = [props.templateName, props.modelId ? `模型 ${props.modelId}` : '']
      .filter(Boolean)
    return parts.join(' · ')
  }
  const parts = [props.versionNo, props.code].filter(Boolean)
  return parts.join(' · ')
})

const capabilityStats = computed(() => {
  const items: {
    key: string
    label: string
    count: number
    icon: typeof Wrench
    title: string
  }[] = []
  if (props.skillCount) {
    items.push({
      key: 'skill',
      label: '技能',
      count: props.skillCount,
      icon: Sparkles,
      title: props.skillNames?.length ? props.skillNames.join('、') : '',
    })
  }
  if (props.toolCount) {
    items.push({
      key: 'tool',
      label: '工具',
      count: props.toolCount,
      icon: Wrench,
      title: props.toolNames?.length ? props.toolNames.join('、') : '',
    })
  }
  if (props.mcpCount) {
    items.push({
      key: 'mcp',
      label: 'MCP',
      count: props.mcpCount,
      icon: Plug,
      title: props.mcpNames?.length ? props.mcpNames.join('、') : '',
    })
  }
  if (props.a2uiCount) {
    items.push({
      key: 'a2ui',
      label: 'A2UI',
      count: props.a2uiCount,
      icon: LayoutTemplate,
      title: props.a2uiNames?.length ? props.a2uiNames.join('、') : '',
    })
  }
  return items
})

const footerMeta = computed(() => {
  if (props.recentActivity) return props.recentActivity
  if (props.sourceHint) return props.sourceHint
  return ''
})
</script>

<template>
  <article
    class="agent-card"
    :class="kind === 'agent' ? 'agent-card--agent' : 'agent-card--avatar'"
  >
    <header class="agent-card__head">
      <div
        class="agent-card__icon"
        :class="kind === 'agent' ? 'agent-card__icon--agent' : 'agent-card__icon--avatar'"
      >
        <img
          v-if="showIconImage"
          :src="iconUrl"
          :alt="name"
          class="agent-card__icon-img"
          @error="iconLoadFailed = true"
        >
        <component :is="iconComponent" v-else :size="18" stroke-width="1.65" />
      </div>

      <div class="agent-card__title-block">
        <div class="agent-card__title-row">
          <h3 class="agent-card__title">{{ name }}</h3>
          <span
            class="agent-card__kind"
            :class="kind === 'agent' ? 'agent-card__kind--agent' : 'agent-card__kind--avatar'"
          >
            {{ resolvedKindLabel }}
          </span>
        </div>
        <p v-if="contextLine" class="agent-card__context">{{ contextLine }}</p>
      </div>
    </header>

    <p class="agent-card__desc">{{ desc || '暂无描述' }}</p>

    <div v-if="capabilityStats.length" class="agent-card__caps">
      <span
        v-for="item in capabilityStats"
        :key="item.key"
        class="agent-card__pill"
        :class="`agent-card__pill--${item.key}`"
        :title="item.title || undefined"
      >
        <component :is="item.icon" :size="11" stroke-width="2" aria-hidden="true" />
        <span class="agent-card__pill-count">{{ item.count }}</span>
        <span class="agent-card__pill-label">{{ item.label }}</span>
      </span>
    </div>
    <p v-else class="agent-card__cap-empty">暂无能力绑定</p>

    <footer class="agent-card__foot">
      <span v-if="footerMeta" class="agent-card__meta">{{ footerMeta }}</span>
      <span v-else class="agent-card__meta agent-card__meta--empty">—</span>

      <div class="agent-card__actions">
        <button
          v-if="source === 'local'"
          type="button"
          class="agent-card__icon-btn agent-card__icon-btn--danger"
          title="删除"
          @click.stop="emit('delete')"
        >
          <Trash2 :size="12" />
        </button>
        <button
          v-if="source === 'local'"
          type="button"
          class="agent-card__icon-btn"
          title="配置"
          @click.stop="emit('config')"
        >
          <Settings :size="12" />
        </button>
        <button
          v-if="syncable"
          type="button"
          class="agent-card__cta"
          :disabled="syncing"
          @click="emit('summon')"
        >
          {{ syncing ? '召唤中…' : '召唤' }}
        </button>
        <button
          v-else
          type="button"
          class="agent-card__cta agent-card__cta--solid"
          @click="emit('use')"
        >
          立即使用
        </button>
      </div>
    </footer>
  </article>
</template>

<style scoped>
.agent-card {
  display: flex;
  flex-direction: column;
  min-height: 188px;
  padding: 15px 15px 12px;
  border: 1px solid v-bind('C.border');
  border-radius: 16px;
  background: linear-gradient(165deg, v-bind('C.panel') 0%, v-bind('C.panelAlt') 100%);
  box-shadow: 0 1px 0 rgba(255, 255, 255, 0.65) inset;
  transition:
    border-color 0.2s ease,
    box-shadow 0.2s ease,
    transform 0.2s ease;
}

.agent-card:hover {
  border-color: rgba(31, 143, 99, 0.22);
  box-shadow:
    0 1px 0 rgba(255, 255, 255, 0.65) inset,
    0 12px 32px rgba(43, 54, 40, 0.07);
  transform: translateY(-2px);
}

.agent-card--avatar:hover {
  border-color: rgba(53, 92, 155, 0.2);
}

.agent-card__head {
  display: flex;
  gap: 12px;
  margin-bottom: 11px;
}

.agent-card__icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 40px;
  height: 40px;
  border-radius: 13px;
  flex-shrink: 0;
  overflow: hidden;
  box-shadow: 0 2px 8px rgba(43, 54, 40, 0.06);
}

.agent-card__icon--agent {
  background: v-bind('C.accentSoft');
  color: v-bind('C.accent');
}

.agent-card__icon--avatar {
  background: v-bind('C.blueSoft');
  color: v-bind('C.blue');
}

.agent-card__icon-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.agent-card__title-block {
  min-width: 0;
  flex: 1;
  padding-top: 1px;
}

.agent-card__title-row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 8px;
}

.agent-card__title {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  line-height: 1.3;
  letter-spacing: -0.01em;
  color: v-bind('C.text');
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.agent-card__kind {
  flex-shrink: 0;
  margin-top: 1px;
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 10px;
  font-weight: 500;
  line-height: 1.45;
}

.agent-card__kind--agent {
  background: v-bind('C.accentSoft');
  color: v-bind('C.accentStrong');
}

.agent-card__kind--avatar {
  background: v-bind('C.blueSoft');
  color: v-bind('C.blue');
}

.agent-card__context {
  margin: 4px 0 0;
  font-size: 10px;
  line-height: 1.4;
  color: v-bind('C.textFaint');
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
}

.agent-card__desc {
  margin: 0;
  font-size: 12px;
  line-height: 1.58;
  color: v-bind('C.textMute');
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  min-height: 2.95em;
}

.agent-card__caps {
  display: flex;
  flex-wrap: nowrap;
  align-items: center;
  gap: 5px;
  margin-top: 10px;
}

.agent-card__pill {
  display: inline-flex;
  align-items: center;
  flex: 0 0 auto;
  gap: 3px;
  padding: 2px 7px;
  border-radius: 999px;
  border: 1px solid v-bind('C.border');
  background: rgba(255, 255, 255, 0.55);
  color: v-bind('C.textDim');
  white-space: nowrap;
  transition:
    border-color 0.18s ease,
    background-color 0.18s ease,
    color 0.18s ease;
}

.agent-card:hover .agent-card__pill {
  background: v-bind('C.panel');
}

.agent-card__pill :deep(svg) {
  flex-shrink: 0;
}

.agent-card__pill--skill {
  color: v-bind('C.olive');
}

.agent-card__pill--tool {
  color: v-bind('C.textDim');
}

.agent-card__pill--mcp {
  color: v-bind('C.blue');
}

.agent-card__pill--a2ui {
  color: v-bind('C.amber');
}

.agent-card__pill-count {
  flex-shrink: 0;
  font-size: 11px;
  font-weight: 600;
  line-height: 1;
  color: v-bind('C.text');
  font-variant-numeric: tabular-nums;
}

.agent-card__pill-label {
  font-size: 10px;
  line-height: 1;
}

.agent-card__cap-empty {
  margin: 10px 0 0;
  font-size: 10px;
  line-height: 1.4;
  color: v-bind('C.textFaint');
}

.agent-card__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-top: auto;
  padding-top: 11px;
  border-top: 1px solid v-bind('C.border');
}

.agent-card__meta {
  min-width: 0;
  font-size: 10px;
  line-height: 1.4;
  color: v-bind('C.textFaint');
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.agent-card__meta--empty {
  opacity: 0.35;
}

.agent-card__actions {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
}

.agent-card__icon-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 26px;
  border: 1px solid v-bind('C.border');
  border-radius: 8px;
  background: transparent;
  cursor: pointer;
  transition: background 0.18s ease;
}

.agent-card__icon-btn--danger {
  color: v-bind('C.danger');
  border-color: rgba(194, 65, 65, 0.22);
}

.agent-card__icon-btn--danger:hover {
  background: v-bind('C.dangerSoft');
}

.agent-card__icon-btn:hover {
  background: v-bind('C.panelAlt');
}

.agent-card__cta {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  height: 28px;
  padding: 0 12px;
  border: 1px solid v-bind('C.borderStrong');
  border-radius: 9px;
  background: v-bind('C.panel');
  color: v-bind('C.textDim');
  font-size: 11px;
  font-weight: 500;
  line-height: 1;
  cursor: pointer;
  transition:
    background 0.18s ease,
    border-color 0.18s ease,
    color 0.18s ease;
}

.agent-card__cta:hover:not(:disabled) {
  border-color: rgba(31, 143, 99, 0.35);
  color: v-bind('C.accentStrong');
  background: v-bind('C.accentSoft');
}

.agent-card__cta--solid {
  border-color: transparent;
  background: v-bind('C.text');
  color: v-bind('C.onDark');
}

.agent-card__cta--solid:hover:not(:disabled) {
  background: v-bind('C.accentStrong');
  color: v-bind('C.onDark');
  border-color: transparent;
}

.agent-card__cta:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}

@media (prefers-reduced-motion: reduce) {
  .agent-card,
  .agent-card__pill,
  .agent-card__cta {
    transition: none;
  }

  .agent-card:hover {
    transform: none;
  }
}
</style>
