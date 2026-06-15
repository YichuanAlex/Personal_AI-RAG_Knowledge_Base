<template>
  <div class="app-shell">
    <h1>AgentRT</h1>
    <p>Loading...</p>
  </div>
</template>

<script setup lang="ts">
// Minimal Vue shell — subsequent tasks will add real UI
</script>

<style>
body {
  margin: 0;
  font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif;
  background: #1a1a2e;
  color: #e0e0e0;
}

.app-shell {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  height: 100vh;
}

.app-shell h1 {
  font-size: 2rem;
  margin-bottom: 0.5rem;
}
</style>
