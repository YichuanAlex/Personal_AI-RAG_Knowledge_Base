<script setup lang="ts">
import { computed } from 'vue'
import { C } from '@/theme/colors'
import {
  CYCLE_KIND_OPTIONS,
  WEEKDAY_OPTIONS,
  defaultOnceAtMs,
  formatTimeValue,
  mergeOnceDateTime,
  oncePartsFromMs,
  parseTimeValue,
  type ScheduleForm,
  type ScheduleMode,
} from './automationSchedule'

const schedule = defineModel<ScheduleForm>({ required: true })

const modeTabs: { id: ScheduleMode; label: string }[] = [
  { id: 'cycle', label: '周期' },
  { id: 'interval', label: '按间隔' },
  { id: 'once', label: '单次' },
]

const cycleTime = computed({
  get: () => formatTimeValue(schedule.value.hour, schedule.value.minute),
  set: (value: string | null) => {
    if (!value) return
    const parsed = parseTimeValue(value)
    if (parsed) {
      schedule.value.hour = parsed.hour
      schedule.value.minute = parsed.minute
    }
  },
})

function setMode(mode: ScheduleMode) {
  if (schedule.value.mode === mode) return
  schedule.value.mode = mode
  if (mode === 'once') {
    const ms = schedule.value.onceAtMs ?? defaultOnceAtMs()
    schedule.value.onceAtMs = ms
    const parts = oncePartsFromMs(ms)
    schedule.value.onceDate = parts.date
    schedule.value.onceTime = parts.time
  }
}

function toggleWeekday(day: number) {
  const set = new Set(schedule.value.weekdays)
  if (set.has(day)) set.delete(day)
  else set.add(day)
  schedule.value.weekdays = WEEKDAY_OPTIONS.map((o) => o.value).filter((v) => set.has(v))
}

function isWeekdayActive(day: number): boolean {
  return schedule.value.weekdays.includes(day)
}

function syncOnceAtMs() {
  schedule.value.onceAtMs = mergeOnceDateTime(schedule.value.onceDate, schedule.value.onceTime)
}

function onOnceTimeChange(value: string | null) {
  if (value) schedule.value.onceTime = value
  syncOnceAtMs()
}

function onOnceDateChange(value: string | null) {
  if (value) schedule.value.onceDate = value
  syncOnceAtMs()
}
</script>

<template>
  <div class="schedule-fields">
    <div class="mode-tabs">
      <button
        v-for="tab in modeTabs"
        :key="tab.id"
        type="button"
        class="mode-tab"
        :class="{ 'mode-tab--active': schedule.mode === tab.id }"
        :style="{
          background: schedule.mode === tab.id ? 'rgba(24,33,22,0.08)' : 'transparent',
          color: schedule.mode === tab.id ? C.text : C.textMute,
        }"
        @click="setMode(tab.id)"
      >
        {{ tab.label }}
      </button>
    </div>

    <!-- 周期：频率下拉 + 时间 -->
    <div v-if="schedule.mode === 'cycle'" class="schedule-row">
      <ElSelect
        v-model="schedule.cycleKind"
        class="ep-field-inline ep-field--112"
        popper-class="ep-popper"
      >
        <ElOption
          v-for="opt in CYCLE_KIND_OPTIONS"
          :key="opt.value"
          :label="opt.label"
          :value="opt.value"
        />
      </ElSelect>
      <ElTimePicker
        v-model="cycleTime"
        format="HH:mm"
        value-format="HH:mm"
        :clearable="false"
        placeholder="选择时间"
        class="schedule-el-picker schedule-el-time"
      />
    </div>

    <!-- 按间隔：每 N 小时 + 星期多选（同一行） -->
    <div v-else-if="schedule.mode === 'interval'" class="schedule-row schedule-row--interval">
      <span class="schedule-label" :style="{ color: C.textMute }">每</span>
      <ElInputNumber
        v-model="schedule.intervalHours"
        :min="1"
        :max="24"
        :controls="false"
        class="ep-number-inline"
      />
      <span class="schedule-label" :style="{ color: C.textMute }">小时</span>
      <div class="weekday-row">
        <button
          v-for="opt in WEEKDAY_OPTIONS"
          :key="opt.value"
          type="button"
          class="weekday-chip"
          :class="{ 'weekday-chip--active': isWeekdayActive(opt.value) }"
          :style="{
            borderColor: C.border,
            background: isWeekdayActive(opt.value) ? 'rgba(24,33,22,0.08)' : C.panel,
            color: isWeekdayActive(opt.value) ? C.text : C.textMute,
          }"
          @click="toggleWeekday(opt.value)"
        >
          {{ opt.label }}
        </button>
      </div>
    </div>

    <!-- 单次：时间 + 日期 -->
    <div v-else class="schedule-row schedule-row--once">
      <ElTimePicker
        :model-value="schedule.onceTime"
        format="HH:mm"
        value-format="HH:mm"
        :clearable="false"
        placeholder="选择时间"
        class="schedule-el-picker schedule-el-time schedule-el-time--compact"
        @update:model-value="onOnceTimeChange"
      />
      <ElDatePicker
        :model-value="schedule.onceDate"
        type="date"
        format="YYYY/MM/DD ddd"
        value-format="YYYY-MM-DD"
        :clearable="false"
        placeholder="选择日期"
        class="schedule-el-picker schedule-el-date"
        @update:model-value="onOnceDateChange"
      />
    </div>
  </div>
</template>

<style scoped>
.schedule-fields {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.mode-tabs {
  display: inline-flex;
  align-self: flex-start;
  gap: 2px;
  padding: 3px;
  border-radius: 12px;
  background: rgba(24, 33, 22, 0.04);
}

.mode-tab {
  border: none;
  border-radius: 10px;
  padding: 6px 14px;
  font-size: 13px;
  cursor: pointer;
  transition: background 0.15s;
}

.schedule-row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.schedule-row--interval {
  flex-wrap: nowrap;
  overflow-x: auto;
  padding-bottom: 2px;
}

.schedule-row--once {
  align-items: center;
  flex-wrap: nowrap;
}

.schedule-label {
  font-size: 14px;
  flex-shrink: 0;
}

.weekday-row {
  display: flex;
  flex-wrap: nowrap;
  gap: 6px;
  flex: 1;
  min-width: 0;
}

.weekday-chip {
  min-width: 44px;
  height: 34px;
  border: 1px solid;
  border-radius: 10px;
  font-size: 13px;
  cursor: pointer;
  transition: all 0.15s;
  flex-shrink: 0;
}

.schedule-el-time {
  width: 120px;
}

.schedule-el-time--compact {
  width: 112px;
}

.schedule-el-date {
  flex: 1;
  min-width: 0;
}
</style>
