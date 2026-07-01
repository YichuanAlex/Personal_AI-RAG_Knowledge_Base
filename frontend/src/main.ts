import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import dayjs from 'dayjs'
import 'dayjs/locale/zh-cn'
import WinDesignNext from 'win-design-next'
import 'element-plus/dist/index.css'
import 'win-design-next/dist/index.css'
import './style.css'
import './theme/element-plus.css'
import 'agentrt-chat/dist/agentrt-chat.css'
import App from './App.vue'
import router from './router'
import { useUserStore } from '@/stores/user'

dayjs.locale('zh-cn')

const app = createApp(App)
const pinia = createPinia()
app.use(pinia)
app.use(router)
app.use(WinDesignNext)
app.use(ElementPlus, { locale: zhCn })

const userStore = useUserStore(pinia)
void userStore.fetchMe().catch(() => userStore.init())

app.mount('#app')
