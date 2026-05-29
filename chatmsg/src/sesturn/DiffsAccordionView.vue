<template>
  <div v-if="messageDiffs.length" data-slot="session-turn-accordion" class="mt-2 space-y-1">
    <div
      v-for="diff in messageDiffs.slice(0, store.diffLimit)"
      :key="diff.file"
      data-slot="session-turn-accordion-item"
      class="overflow-hidden rounded border border-zinc-200 bg-white"
    >
      <button
        type="button"
        class="flex w-full items-center justify-between gap-2 bg-zinc-50/80 px-2 py-1 text-left text-sm"
        data-slot="session-turn-accordion-trigger-content"
        @click="toggleFile(diff.file!)"
      >
        <div data-slot="session-turn-file-info" class="min-w-0 flex-1">
          <div data-slot="session-turn-file-path" class="flex flex-wrap items-baseline gap-1 break-all text-xs">
            <span v-if="diff.file?.includes('/')" data-slot="session-turn-directory"
              >\u202A{{ dirPart(diff.file!) }}\u202C</span
            >
            <span data-slot="session-turn-filename" class="font-mono text-xs font-medium">
              {{ filePart(diff.file!) }}
            </span>
          </div>
        </div>
        <div data-slot="session-turn-accordion-actions" class="shrink-0 text-xs text-zinc-500">
          <component :is="DiffChanges" v-if="DiffChanges" :changes="diff" />
          <span v-else class="text-[10px]">+{{ diff.additions }} -{{ diff.deletions }}</span>
        </div>
        <span class="text-zinc-400" aria-hidden="true">{{ open(diff.file!) ? "▾" : "▸" }}</span>
      </button>
      <div
        v-show="open(diff.file!)"
        data-slot="session-turn-accordion-content"
        class="border-t border-zinc-100 p-2"
      >
        <component
          v-if="DiffC"
          :is="DiffC"
          :before="{
            name: diff.file!,
            contents: diff.before!,
          }"
          :after="{
            name: diff.file!,
            contents: diff.after!,
          }"
        />
        <pre v-else class="max-h-64 overflow-auto text-[10px]">[inject DiffComponent]</pre>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { inject, type Component } from "vue"
import type { FileDiff } from "../shared/sdk"
import { PathUtil } from "../shared/agutils/PathUtil"
import { DiffChangesKey, DiffComponentKey } from "../widget/context/render-keys"
import type { TurnTypes } from "./TurnTypes"

const props = defineProps<{
  messageDiffs: FileDiff[]
  store: TurnTypes.LocalStore
  diffComponent: object
}>()

const DiffC = inject<Component | undefined>(DiffComponentKey, undefined)
const DiffChanges = inject<Component | undefined>(DiffChangesKey, undefined)

function dirPart(f: string) {
  return PathUtil.getDirectory(f)
}
function filePart(f: string) {
  return PathUtil.getFilename(f)
}
function open(f: string) {
  return props.store.diffsOpen.includes(f)
}
function toggleFile(f: string) {
  const cur = [...props.store.diffsOpen]
  const i = cur.indexOf(f)
  if (i === -1) cur.push(f)
  else cur.splice(i, 1)
  props.store.diffsOpen = cur
}
</script>
