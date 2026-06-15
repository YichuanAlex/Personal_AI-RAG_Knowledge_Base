import { defineConfig } from 'vite';

export default defineConfig({
  build: {
    rollupOptions: {
      external: ['electron', 'electron-log', 'electron-store', 'electron-updater'],
    },
  },
});
