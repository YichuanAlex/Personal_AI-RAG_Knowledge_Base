<script setup lang="ts">
import { computed } from "vue"
import { SyncContext } from "./SyncContext"
import { useLanguage } from "../runtime/i18n/LanguageContext"
import { Button } from "../widget/button/Button"

export type DeleteSessionProps = {
  sessionID: string
  onDelete: (sessionID: string) => Promise<void>
}

const props = defineProps<DeleteSessionProps>()

const emit = defineEmits<{
  close: []
}>()

const sync = SyncContext.use()
const language = useLanguage()

const title = computed(() => sync.session.get(props.sessionID)?.title ?? language.t("command.session.new"))
const confirmText = computed(() => language.t("session.delete.confirm", { name: title.value }))

async function confirmDelete(): Promise<void> {
  await props.onDelete(props.sessionID)
  emit("close")
}
</script>

<template>
  <div class="flex flex-col gap-4 pl-2 pr-2 pb-3">
    <h3 class="font-medium">{{ language.t("session.delete.title") }}</h3>
    <p class="text-sm">
      {{ confirmText }}
    </p>
    <div class="flex justify-end gap-2">
      <Button.View variant="secondary" size="large" @click="emit('close')">
        {{ language.t("common.cancel") }}
      </Button.View>
      <Button.View variant="primary" size="large" @click="confirmDelete">
        {{ language.t("session.delete.button") }}
      </Button.View>
    </div>
  </div>
</template>
