<template>
  <div class="app-shell">
    <h1>AgentRT</h1>

    <div class="ipc-test-panel">
      <h2>IPC Test Panel</h2>
      <div class="test-buttons">
        <button @click="testIpc">Test IPC</button>
        <button @click="minimizeWindow">Minimize</button>
        <button @click="closeWindow">Close</button>
      </div>
      <div v-if="testResults" class="test-results">
        <p><strong>backend:getUrl:</strong> {{ testResults.url }}</p>
        <p><strong>backend:getMode:</strong> {{ testResults.mode }}</p>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref } from 'vue';

const testResults = ref<{ url: string; mode: string } | null>(null);

async function testIpc() {
  const url = await window.api.invoke('backend:getUrl');
  const mode = await window.api.invoke('backend:getMode');
  testResults.value = { url, mode };
}

function minimizeWindow() {
  window.api.invoke('window:minimize');
}

function closeWindow() {
  window.api.invoke('window:close');
}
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

.ipc-test-panel {
  margin-top: 1rem;
  padding: 1rem 2rem;
  border: 1px solid #333;
  border-radius: 8px;
  background: #22223a;
}

.ipc-test-panel h2 {
  font-size: 1.2rem;
  margin: 0 0 0.8rem;
}

.test-buttons {
  display: flex;
  gap: 0.5rem;
}

.test-buttons button {
  padding: 0.4rem 1rem;
  border: 1px solid #555;
  border-radius: 4px;
  background: #2a2a4e;
  color: #e0e0e0;
  cursor: pointer;
  font-size: 0.9rem;
}

.test-buttons button:hover {
  background: #3a3a6e;
}

.test-results {
  margin-top: 0.8rem;
  font-size: 0.85rem;
}

.test-results p {
  margin: 0.2rem 0;
}
</style>
