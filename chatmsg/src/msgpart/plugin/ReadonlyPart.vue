<template>
  <BasicTool
    icon="form"
    :trigger="triggerInfo"
    :hide-details="hideDetails"
    :default-open="defaultOpen"
    :force-open="forceOpen"
    :locked="locked"
  >
    <template #default>
      <div data-component="submission-readonly-fields" class="space-y-2 px-3 py-2 text-sm">
        <div v-if="part.description" data-slot="submission-part-description" class="text-zinc-600 mb-2">
          {{ part.description }}
        </div>
        <!-- 按分组展示 -->
        <div v-for="(gFields, gName) in fieldsByGroup" :key="gName" class="readonly-group">
          <div v-if="gName && hasGroups" class="readonly-group__title">{{ gName }}</div>
          <div v-for="field in gFields" :key="field.id" data-slot="submission-part-field-item" class="flex gap-2">
            <span data-slot="submission-part-field-label" class="text-zinc-500">{{ field.label }}</span>
            <span v-if="submittedValues && hasValue(field.id)" data-slot="submission-part-field-value" class="text-zinc-800 font-medium">
              {{ formatValue(field.id) }}
            </span>
            <span v-else data-slot="submission-part-field-kind" class="text-zinc-400">--未填写--</span>
          </div>
        </div>
      </div>
    </template>
  </BasicTool>
</template>

<script setup lang="ts">
import { computed } from "vue"
import type { PluginField } from "../../shared/sdk"
import BasicTool from "../tools/shared/BasicTool.vue"

const props = withDefaults(
  defineProps<{
    part: {
      pluginID: string
      title: string
      description?: string
      submitLabel?: string
      fields: PluginField[]
      metadata?: Record<string, unknown>
    }
    hideDetails?: boolean
    defaultOpen?: boolean
    forceOpen?: boolean
    locked?: boolean
  }>(),
  {
    hideDetails: false,
    defaultOpen: false,
    forceOpen: false,
    locked: false,
  },
)

const submittedValues = computed(() => {
  const answers = props.part.metadata?.answers ?? null
  return answers as Record<string, unknown> | null
})

// 将字段按分组归类
const fieldsByGroup = computed(() => {
  const result: Record<string, PluginField[]> = {}
  for (const field of props.part.fields) {
    const g = field.group ?? ""
    if (!result[g]) result[g] = []
    result[g].push(field)
  }
  return result
})

// 是否有实际分组（≥2 个不同 group 或有非空 group）
const hasGroups = computed(() => {
  const groupKeys = Object.keys(fieldsByGroup.value)
  return groupKeys.length > 1 || groupKeys.some((g) => g !== "")
})

function hasValue(fieldId: string): boolean {
  if (!submittedValues.value) return false
  const v = submittedValues.value[fieldId]
  return v !== undefined && v !== null && v !== ""
}

function formatValue(fieldId: string): string {
  if (!submittedValues.value) return ""
  const v = submittedValues.value[fieldId]
  if (v === undefined || v === null) return ""
  if (Array.isArray(v)) return v.join(", ")
  return String(v)
}

const filledCount = computed(() => {
  if (!submittedValues.value) return 0
  return props.part.fields.filter((f) => hasValue(f.id)).length
})

const triggerInfo = computed(() => ({
  title: props.part.title,
  subtitle: hasGroups.value
    ? `${Object.keys(fieldsByGroup.value).filter((g) => g !== "").length} 个分组 · 已填写 ${filledCount.value} 个字段`
    : `已填写 ${filledCount.value} 个字段`,
  titleClass: "text-sm font-medium text-zinc-900",
  subtitleClass: "text-xs text-zinc-500",
}))
</script>