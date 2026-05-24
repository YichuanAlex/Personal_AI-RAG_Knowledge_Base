<template>
  <div v-if="diagnostics.length > 0" data-component="diagnostics">
    <div v-for="(diagnostic, i) in diagnostics" :key="i" data-slot="diagnostic">
      <span data-slot="diagnostic-label">{{ t("ui.messagePart.diagnostic.error") }}</span>
      <span data-slot="diagnostic-location">
        [{{ diagnostic.range.start.line + 1 }}:{{ diagnostic.range.start.character + 1 }}]
      </span>
      <span data-slot="diagnostic-message">{{ diagnostic.message }}</span>
    </div>
  </div>
</template>

<script setup lang="ts">
import type { I18nLike } from "../../shared/types/i18n"
import type { PartDiagnostic } from "./PartDiagnostics"

defineProps<{
  diagnostics: PartDiagnostic[]
  t: I18nLike["t"]
}>()
</script>
