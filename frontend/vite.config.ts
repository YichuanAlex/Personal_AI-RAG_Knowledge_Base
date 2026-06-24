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
