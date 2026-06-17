<script setup lang="ts">
defineProps<{
  expanded?: boolean
}>()
</script>

<template>
  <svg
    class="session-meta-chevron"
    :class="{ 'session-meta-chevron--expanded': expanded }"
    xmlns="http://www.w3.org/2000/svg"
    width="12"
    height="12"
    viewBox="0 0 12 12"
    fill="none"
    aria-hidden="true"
  >
    <path
      d="M2.75 4.25L6 7.5L9.25 4.25"
      stroke="currentColor"
      stroke-width="1.5"
      stroke-linecap="round"
      stroke-linejoin="round"
    />
  </svg>
</template>

<style scoped>
.session-meta-chevron {
  flex-shrink: 0;
  display: block;
  color: var(--text-weaker, #94a3b8);
  transition:
    transform 0.22s cubic-bezier(0.16, 1, 0.3, 1),
    color 0.15s ease;
}

.session-meta-chevron--expanded {
  transform: rotate(180deg);
  color: var(--text-weak, #64748b);
}
</style>
