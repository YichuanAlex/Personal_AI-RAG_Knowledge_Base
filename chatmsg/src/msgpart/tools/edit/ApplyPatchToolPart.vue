<template>
  <BasicTool
    :status="props.status"
    :output="props.output"
    :error-message="props.errorMessage"
    icon="code-lines"
    :hide-details="props.hideDetails"
    :default-open="props.defaultOpen"
    :force-open="props.forceOpen"
    :locked="props.locked"
    :trigger-shimmer="triggerShimmer"
    :trigger="{
      title: t('ui.tool.patch'),
      subtitle: subtitle,
    }"
  >
    <div v-if="files.length" data-component="apply-patch-files" class="space-y-3">
      <div v-for="(file, idx) in files" :key="idx" data-component="apply-patch-file" class="rounded border border-zinc-100 p-2">
        <div data-slot="apply-patch-file-header" class="mb-1 flex flex-wrap items-center gap-2 text-xs">
          <span
            v-if="file.type === 'delete'"
            data-slot="apply-patch-file-action"
            data-type="delete"
          >{{ t("ui.patch.action.deleted") }}</span>
          <span
            v-else-if="file.type === 'add'"
            data-slot="apply-patch-file-action"
            data-type="add"
          >{{ t("ui.patch.action.created") }}</span>
          <span
            v-else-if="file.type === 'move'"
            data-slot="apply-patch-file-action"
            data-type="move"
          >{{ t("ui.patch.action.moved") }}</span>
          <span v-else data-slot="apply-patch-file-action" data-type="update">{{ t("ui.patch.action.patched") }}</span>
          <span data-slot="apply-patch-file-path">{{ file.relativePath }}</span>
          <component
            :is="DiffChanges"
            v-if="file.type !== 'delete' && DiffChanges"
            :changes="{ additions: file.additions, deletions: file.deletions }"
          />
          <span v-else-if="file.type === 'delete'" data-slot="apply-patch-deletion-count">-{{ file.deletions }}</span>
        </div>
        <div v-if="file.type !== 'delete'" data-component="apply-patch-file-diff">
          <component
            v-if="DiffC"
            :is="DiffC"
            :before="{ name: file.filePath, contents: file.before }"
            :after="{ name: file.filePath, contents: file.after }"
          />
          <pre v-else class="max-h-48 overflow-auto text-xs">{{ file.before }} → {{ file.after }}</pre>
        </div>
      </div>
    </div>
  </BasicTool>
</template>

<script setup lang="ts">
import { computed, inject, type Component } from "vue"
import { SessionDataContext } from "../../../session/SessionDataContext"
import { DiffChangesKey, DiffComponentKey } from "../../../widget/context/render-keys"
import BasicTool from "../shared/BasicTool.vue"
import { useI18n } from "../../../widget/context"
import type { ToolProps } from "../../registry/ToolRegistry"

export type ApplyPatchFile = {
  filePath: string
  relativePath: string
  type: "add" | "update" | "delete" | "move"
  diff: string
  before: string
  after: string
  additions: number
  deletions: number
  movePath?: string
}

const props = defineProps<ToolProps>()

const data = SessionDataContext.use()
const { t } = useI18n()

const DiffC = inject<Component | undefined>(DiffComponentKey, undefined)
const DiffChanges = inject<Component | undefined>(DiffChangesKey, undefined)

const files = computed(() => (props.metadata?.files ?? []) as ApplyPatchFile[])

const triggerShimmer = computed(() => props.status === "running" && files.value.length === 0)

const subtitle = computed(() => {
  const c = files.value.length
  if (c === 0) return ""
  return `${c} ${t(c > 1 ? "ui.common.file.other" : "ui.common.file.one")}`
})
</script>
