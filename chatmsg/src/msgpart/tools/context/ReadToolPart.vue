<template>
  <div>
    <BasicTool
    :status="props.status"
    :output="props.output"
    :error-message="props.errorMessage"
      icon="glasses"
      :hide-details="props.hideDetails"
      :default-open="props.defaultOpen"
      :force-open="props.forceOpen"
      :locked="props.locked"
      :trigger="{
        title: t('ui.tool.read'),
        subtitle: filePathName,
        args: readArgs,
      }"
    />
    <div
      v-for="filepath in loaded"
      :key="filepath"
      data-component="tool-loaded-file"
    >
      <Icon name="enter" size="small" />
      <span>
        {{ t("ui.tool.loaded") }} {{ PartText.relativizeProjectPaths(filepath, data.directory) }}
      </span>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from "vue"
import { PathUtil } from "../../../shared/agutils/PathUtil"
import { SessionDataContext } from "../../../session/SessionDataContext"
import BasicTool from "../shared/BasicTool.vue"
import Icon from "../../../widget/icon/Icon.vue"
import { useI18n } from "../../../widget/context"
import { PartText } from "../../core/PartText"
import type { ToolProps } from "../../registry/ToolRegistry"

const props = defineProps<ToolProps>()

const data = SessionDataContext.use()
const { t } = useI18n()

const readArgs = computed(() => {
  const a: string[] = []
  if (props.input.offset) a.push("offset=" + props.input.offset)
  if (props.input.limit) a.push("limit=" + props.input.limit)
  return a
})
const filePathName = computed(() => {
  const p = props.input.filePath ?? props.input.path
  return p ? PathUtil.getFilename(String(p)) : ""
})

const loaded = computed(() => {
  if (props.status !== "completed") return [] as string[]
  const v = props.metadata?.loaded
  if (!v || !Array.isArray(v)) return []
  return v.filter((p): p is string => typeof p === "string")
})
</script>
