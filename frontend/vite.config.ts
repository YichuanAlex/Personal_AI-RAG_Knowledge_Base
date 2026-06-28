import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import tailwindcss from '@tailwindcss/vite'
import { resolve } from 'path'

// https://vite.dev/config/
export default defineConfig({
  plugins: [vue(), tailwindcss()],
  resolve: {
    alias: [
      // 更具体的路径必须在前，避免 agentrt-chat → index.js 吞掉子路径 import
      {
        find: 'agentrt-chat/dist/agentrt-chat.css',
        replacement: resolve(__dirname, '../chatmsg/dist/agentrt-chat.css'),
      },
      {
        find: 'agentrt-chat',
        replacement: resolve(__dirname, '../chatmsg/dist/index.js'),
      },
      {
        find: '@',
        replacement: resolve(__dirname, 'src'),
      },
    ],
  },
  server: {
    proxy: {
      // AgentCC 客户端目录（须写在 /api 之前）
      '/agentcc': {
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
