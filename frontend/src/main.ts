import { createApp } from 'vue'
import { createPinia } from 'pinia'
import WinDesignNext from 'win-design-next'
import 'win-design-next/dist/index.css'
import 'agentrt-chat/dist/agentrt-chat.css'
import './style.css'
import App from './App.vue'

createApp(App).use(createPinia()).use(WinDesignNext).mount('#app')
