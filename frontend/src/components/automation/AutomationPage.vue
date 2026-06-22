<script setup lang="ts">
import { AUTOMATIONS } from '@/mock/data'
import { C } from '@/theme/colors'
import AutomationCard from './AutomationCard.vue'
</script>

<template>
  <div
    class="flex-1 overflow-y-auto px-6 py-6"
    :style="{ background: C.mainBg }"
  >
    <!-- Header -->
    <div class="mb-5 flex items-center justify-between">
      <div>
        <h2
          class="text-[24px] font-semibold"
          :style="{ color: C.text }"
        >
          自动化
        </h2>
        <p class="mt-1 text-sm" :style="{ color: C.textMute }">
          定时任务与事件驱动流程
        </p>
      </div>
      <button
        class="rounded-2xl px-4 py-2 text-sm transition-all hover:opacity-90"
        :style="{ background: C.text, color: '#fff' }"
      >
        新建自动化
      </button>
    </div>

    <!-- Card list -->
    <div class="space-y-3">
      <AutomationCard
        v-for="item in AUTOMATIONS"
        :key="item.name"
        :name="item.name"
        :trigger="item.trigger"
        :owner="item.owner"
        :status="item.status"
        :result="item.result"
      />
    </div>
  </div>
</template>

<style scoped>
div {
  scrollbar-width: none;
}
div::-webkit-scrollbar {
  display: none;
}
</style>
