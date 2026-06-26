import { createApp } from 'vue'
import { createPinia } from 'pinia'
import WinDesignNext from 'win-design-next'
import 'win-design-next/dist/index.css'
import './style.css'
import 'agentrt-chat/dist/agentrt-chat.css'
import App from './App.vue'
import router from './router'

createApp(App).use(createPinia()).use(router).use(WinDesignNext).mount('#app')
