<template>
  <div class="app-shell">
    <TitleBar @openSettings="showSettings = true" />
    <SettingsPanel :visible="showSettings" @close="showSettings = false" />
    <div class="app-shell__content">
      <!-- BrowserView area placeholder; BrowserView is managed by MainWindow -->
    </div>
    <StatusBar />
  </div>
</template>

<script setup lang="ts">
import { ref } from 'vue';
import TitleBar from './components/TitleBar.vue';
import SettingsPanel from './components/SettingsPanel.vue';
import StatusBar from './components/StatusBar.vue';

const showSettings = ref(false);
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
  height: 100vh;
  /* TitleBar and StatusBar have their own dark backgrounds.
     Content area is transparent so BrowserView shows through. */
}

.app-shell__content {
  flex: 1;
  overflow: hidden;
  background: transparent; /* BrowserView overlays this area — transparent so chatmsg shows */
}
</style>
