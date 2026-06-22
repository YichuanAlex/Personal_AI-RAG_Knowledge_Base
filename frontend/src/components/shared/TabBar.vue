<script setup lang="ts">
import { ref, computed, watch, onMounted, nextTick } from 'vue'
import { C } from '@/theme/colors'

const props = defineProps<{
  tabs: { id: string; label: string }[]
  activeTab: string
}>()

defineEmits<{
  'update:activeTab': [value: string]
}>()

const tabRefs = ref<Record<string, HTMLElement | null>>({})
const indicatorLeft = ref(0)
const indicatorWidth = ref(0)

function updateIndicator() {
  const el = tabRefs.value[props.activeTab]
  if (el) {
    indicatorLeft.value = el.offsetLeft
    indicatorWidth.value = el.offsetWidth
  }
}

onMounted(() => nextTick(updateIndicator))
watch(() => props.activeTab, () => nextTick(updateIndicator))
</script>

<template>
  <div class="relative flex items-center gap-1">
    <div
      v-for="tab in tabs"
      :ref="(el) => { tabRefs[tab.id] = el as HTMLElement | null }"
      :key="tab.id"
      class="relative cursor-pointer px-3 py-2 text-sm font-medium transition-colors"
      :style="{ color: tab.id === activeTab ? C.text : C.textMute }"
      @click="$emit('update:activeTab', tab.id)"
    >
      {{ tab.label }}
    </div>
    <div
      class="absolute bottom-0 rounded-full transition-all duration-300 ease-in-out"
      :style="{
        left: `${indicatorLeft}px`,
        width: `${indicatorWidth}px`,
        height: '2px',
        backgroundColor: C.accent,
      }"
    />
  </div>
</template>

<style scoped></style>
