<template>
  <div
    v-if="hasContent"
    data-component="turn-action-viewport"
    :data-pending="hasContent ? '' : undefined"
    :data-action-kind="kind"
  >
    <div data-slot="turn-action-surface" data-layout="td-panel" :data-action-kind="kind">
      <div data-slot="turn-action-header">
        <span data-slot="turn-action-header-leading" aria-hidden="true">
          <span data-slot="turn-action-status-dot" />
        </span>
        <span data-slot="turn-action-header-text">
          <span data-slot="turn-action-title">{{ title }}</span>
        </span>
      </div>
      <div data-slot="turn-action-body">
        <slot />
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from "vue"
import { useLanguage } from "../runtime/i18n/LanguageContext"
import { actionZoneTitleKey, type ActionZoneKind } from "./turnActionZone"

const props = withDefaults(
  defineProps<{
    hasContent: boolean
    kind?: ActionZoneKind
  }>(),
  {
    kind: "confirm",
  },
)

const lang = useLanguage()
const t = (k: string) => lang.t(k)

const title = computed(() => t(actionZoneTitleKey(props.kind)))
</script>
