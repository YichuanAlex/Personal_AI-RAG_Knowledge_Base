import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import tailwindcss from '@tailwindcss/vite'
import { resolve } from 'path'

// https://vite.dev/config/
export default defineConfig({
  plugins: [vue(), tailwindcss()],
  resolve: {
    alias: {
      '@': resolve(__dirname, 'src'),
    },
  },
  server: {
    proxy: {
      // AgentCC 客户端 catalog（须写在 /api 之前）
      '/api/client': {
        target: 'http://localhost:8087',
        changeOrigin: true,
      },
      '/agentrt': {
        target: 'http://localhost:5800',
        changeOrigin: true,
      },
      '/api': {
        target: 'http://localhost:5800',
        changeOrigin: true,
      },
    },
  },
})
