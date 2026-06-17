import { createApp } from 'vue'
import WinDesignNext from 'win-design-next'
import 'win-design-next/dist/index.css'
import 'agentrt-chat/dist/agentrt-chat.css'
import './style.css'
import App from './App.vue'

createApp(App).use(WinDesignNext).mount('#app')
