<script setup lang="ts">
import { computed } from 'vue'
import { Check, Loader2, X } from 'lucide-vue-next'
import { C } from '@/theme/colors'
import type { SummonPhase } from '@/stores/agentHub'

const props = defineProps<{
  phase: SummonPhase
}>()

interface Step {
  label: string
  status: 'pending' | 'running' | 'done' | 'failed'
}

const steps = computed<Step[]>(() => {
  const phase = props.phase

  // 判断哪些步骤已确定完成（不含 failed，因为 failed 时需区分是哪一步失败）
  const pullCompleted = ['copying', 'reloading', 'done'].includes(phase)
  const copyCompleted = ['reloading', 'done'].includes(phase)

  // ① 拉取远程仓库
  const pull: Step = {
    label: '拉取远程仓库',
    status: phase === 'pulling' ? 'running'
      : phase === 'failed' && !pullCompleted ? 'failed'
      : pullCompleted ? 'done'
      : 'pending',
  }

  // ② 复制物料文件
  const copy: Step = {
    label: '复制物料文件',
    status: phase === 'copying' ? 'running'
      : phase === 'failed' && pullCompleted && !copyCompleted ? 'failed'
      : copyCompleted ? 'done'
      : 'pending',
  }

  // ③ 刷新物料库
  const reload: Step = {
    label: '刷新物料库',
    status: phase === 'reloading' ? 'running'
      : phase === 'done' ? 'done'
      : 'pending',
  }

  return [pull, copy, reload]
})

/** 进度百分比：0 / 33 / 66 / 100 */
const percent = computed(() => {
  const n = steps.value.filter(s => s.status === 'done').length
  const running = steps.value.findIndex(s => s.status === 'running')
  // 当前 running 的步骤占一半进度（即该步骤的前半已完成，后半进行中）
  if (running >= 0) return Math.round(((n + running * 1 + 0.5) / steps.value.length) * 100)
  if (props.phase === 'done') return 100
  return Math.round((n / steps.value.length) * 100)
})

/** 进度条填充颜色 */
const barColor = computed(() =>
  props.phase === 'failed' ? C.danger : C.accent
)

/** 当前正在执行的步骤描述 */
const phaseText = computed(() => {
  switch (props.phase) {
    case 'pulling':   return '正在拉取远程仓库…'
    case 'copying':   return '正在复制物料文件…'
    case 'reloading': return '正在刷新物料库…'
    case 'done':      return '召唤完成！'
    case 'failed':    return '召唤失败'
    default:          return ''
  }
})

function stepIcon(status: Step['status']) {
  switch (status) {
    case 'done':    return Check
    case 'running': return Loader2
    case 'failed':  return X
    default:        return null
  }
}

function stepColor(status: Step['status']) {
  switch (status) {
    case 'done':    return C.accent
    case 'running': return C.accent
    case 'failed':  return C.danger
    default:        return C.textFaint
  }
}

function stepBg(status: Step['status']) {
  switch (status) {
    case 'done':    return C.accentSoft
    case 'running': return C.accentSoft
    case 'failed':  return C.dangerSoft
    default:        return C.panelAlt
  }
}
</script>

<template>
  <div class="summon-progress">
    <!-- 进度条 -->
    <div class="summon-progress__bar">
      <div class="summon-progress__bar-track">
        <div
          class="summon-progress__bar-fill"
          :style="{ width: `${percent}%`, background: barColor }"
        />
      </div>
      <span class="summon-progress__bar-pct" :style="{ color: barColor }">{{ percent }}%</span>
    </div>

    <!-- 步骤列表 -->
    <ul class="summon-progress__steps">
      <li
        v-for="(step, i) in steps"
        :key="i"
        class="summon-progress__step"
        :class="{ 'summon-progress__step--active': step.status === 'running' }"
      >
        <span
          class="summon-progress__icon"
          :style="{ background: stepBg(step.status), color: stepColor(step.status) }"
        >
          <component
            :is="stepIcon(step.status)"
            v-if="stepIcon(step.status)"
            :size="14"
            :stroke-width="2.5"
            :class="{ 'summon-progress__spin': step.status === 'running' }"
          />
          <span v-else class="summon-progress__dot">{{ i + 1 }}</span>
        </span>
        <span
          class="summon-progress__label"
          :style="{ color: step.status === 'pending' ? C.textFaint : C.text }"
        >
          {{ step.label }}
        </span>
      </li>
    </ul>

    <!-- 状态文字 -->
    <p
      class="summon-progress__text"
      :style="{
        color: phase === 'failed' ? C.danger : phase === 'done' ? C.accentStrong : C.textMute,
      }"
    >
      {{ phaseText }}
    </p>
  </div>
</template>

<style scoped>
.summon-progress {
  padding: 4px 0;
}

/* ── 进度条 ── */

.summon-progress__bar {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 18px;
}

.summon-progress__bar-track {
  flex: 1;
  height: 8px;
  border-radius: 4px;
  background: v-bind('C.panelAlt');
  overflow: hidden;
}

.summon-progress__bar-fill {
  height: 100%;
  border-radius: 4px;
  transition: width 0.5s cubic-bezier(0.4, 0, 0.2, 1), background 0.3s ease;
}

.summon-progress__bar-pct {
  width: 38px;
  text-align: right;
  font-size: 12px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  transition: color 0.3s ease;
}

/* ── 步骤列表 ── */

.summon-progress__steps {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.summon-progress__step {
  display: flex;
  align-items: center;
  gap: 10px;
}

.summon-progress__icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  border-radius: 7px;
  flex-shrink: 0;
  transition: background 0.2s ease, color 0.2s ease;
}

.summon-progress__dot {
  font-size: 11px;
  font-weight: 600;
  opacity: 0.5;
}

.summon-progress__label {
  font-size: 12.5px;
  font-weight: 500;
  line-height: 1.4;
  transition: color 0.2s ease;
}

/* ── 状态文字 ── */

.summon-progress__text {
  margin: 14px 0 0;
  font-size: 12px;
  line-height: 1.4;
  text-align: center;
  transition: color 0.2s ease;
}

/* ── 动画 ── */

.summon-progress__spin {
  animation: summon-spin 1s linear infinite;
}

@keyframes summon-spin {
  from { transform: rotate(0deg); }
  to   { transform: rotate(360deg); }
}

@media (prefers-reduced-motion: reduce) {
  .summon-progress__spin {
    animation: none;
  }
  .summon-progress__bar-fill {
    transition: none;
  }
}
</style>
